import io
import json
import os
import tempfile
from datetime import date, timedelta

from django.conf import settings
from django.core.management import call_command
from django.db import transaction
from django.db.models import F, Sum
from django.http import HttpResponse
from django.shortcuts import get_object_or_404
from rest_framework import viewsets
from rest_framework.response import Response
from rest_framework.views import APIView

from .models import BodyComp, Exercise, FoodEntry, Routine, RoutineExercise, WorkoutSet
from .serializers import BodyCompSerializer, ExerciseSerializer, FoodSerializer, RoutineSerializer, WorkoutSerializer


class ExerciseViewSet(viewsets.ModelViewSet):
    queryset = Exercise.objects.all()
    serializer_class = ExerciseSerializer


class DateFilterMixin:
    """Restrict list results to one day when ?date=YYYY-MM-DD is given."""

    def get_queryset(self):
        queryset = super().get_queryset()
        param = self.request.query_params.get("date")
        if param:
            try:
                day = date.fromisoformat(param)
            except ValueError:
                return queryset.none()
            queryset = queryset.filter(date=day)
        return queryset


class WorkoutViewSet(DateFilterMixin, viewsets.ModelViewSet):
    queryset = WorkoutSet.objects.all()
    serializer_class = WorkoutSerializer


class FoodViewSet(DateFilterMixin, viewsets.ModelViewSet):
    queryset = FoodEntry.objects.all()
    serializer_class = FoodSerializer


class BodyCompViewSet(viewsets.ModelViewSet):
    queryset = BodyComp.objects.all()
    serializer_class = BodyCompSerializer


class RoutineViewSet(viewsets.ModelViewSet):
    queryset = Routine.objects.all()
    serializer_class = RoutineSerializer


class WorkoutToRoutineView(APIView):
    """Create a Routine from workout entries for a specific date."""

    def post(self, request):
        name = request.data.get('name')
        day = request.data.get('date')

        if not name or not day:
            return Response(
                {'error': 'name and date are required'},
                status=400
            )

        if Routine.objects.filter(name=name).exists():
            return Response(
                {'error': f'A routine named "{name}" already exists'},
                status=400
            )

        # Get unique exercises for the date
        workout_sets = WorkoutSet.objects.filter(date=day).exclude(exercise='').order_by('exercise')
        if not workout_sets.exists():
            return Response(
                {'error': 'No workouts found for this date'},
                status=404
            )

        # Create routine + its exercises atomically, so a failure part-way
        # through doesn't leave an empty routine behind.
        with transaction.atomic():
            routine = Routine.objects.create(name=name)

            # Add exercises to routine with their logged defaults
            exercises_added = set()
            for ws in workout_sets:
                if ws.exercise in exercises_added:
                    continue
                exercises_added.add(ws.exercise)
                # Find all sets for this exercise on this date
                all_sets = workout_sets.filter(exercise=ws.exercise)
                # Use the most recent set's values as defaults
                latest = all_sets.order_by("-created_at").first()
                # WorkoutSet.exercise is a free-text name; RoutineExercise
                # needs an Exercise row — resolve or create it by name.
                exercise_obj, _ = Exercise.objects.get_or_create(name=ws.exercise)
                RoutineExercise.objects.create(
                    routine=routine,
                    exercise=exercise_obj,
                    weight=latest.weight,
                    reps=latest.reps,
                    sets=latest.sets,
                    notes=latest.notes
                )

        serializer = RoutineSerializer(routine)
        return Response(serializer.data, status=201)


class RoutinePopulateView(APIView):
    """Populate a day's workout log from a routine's exercises.

    POST /api/routines/<pk>/populate/  body: {"date": "YYYY-MM-DD"} (optional,
    defaults to today). Creates one WorkoutSet per routine exercise using the
    routine's default weight/reps/sets/notes. Exercises that already have a
    log entry on the target date are skipped (so populating twice doesn't
    duplicate). A routine may list the same exercise more than once (e.g. band
    work at two default weights) — every row is materialized, each with its
    own defaults. Returns the created entries and the skipped exercise names.
    """

    def post(self, request, pk):
        routine = get_object_or_404(Routine, pk=pk)

        day_param = request.data.get('date') or date.today().isoformat()
        try:
            day = date.fromisoformat(day_param)
        except (ValueError, TypeError):
            return Response({'error': 'date must be in YYYY-MM-DD format'}, status=400)

        existing = set(
            WorkoutSet.objects.filter(date=day).values_list('exercise', flat=True)
        )

        created = []
        skipped = []
        with transaction.atomic():
            for rex in routine.exercises.select_related('exercise'):
                if rex.exercise.name in existing:
                    skipped.append(rex.exercise.name)
                    continue
                ws = WorkoutSet.objects.create(
                    date=day,
                    exercise=rex.exercise.name,
                    weight=rex.weight,
                    reps=rex.reps,
                    sets=rex.sets,
                    notes=rex.notes,
                )
                # NB: don't add ws.exercise to `existing` here — a routine may
                # legitimately list the same exercise twice (band work at two
                # default weights), and each row gets its own entry. Re-runs
                # stay idempotent because `existing` is loaded from the DB.
                created.append(WorkoutSerializer(ws).data)

        return Response(
            {
                'routine': routine.name,
                'date': day.isoformat(),
                'created': created,
                'skipped': skipped,
            },
            status=201,
        )


class SummaryView(APIView):
    """Dashboard aggregates: today's food, 7-day calorie trend,
    latest vs baseline body comp, and 7-day training volume."""

    def get(self, request):
        today = date.today()
        week_ago = today - timedelta(days=6)

        # 7-day calorie/protein series (zero-filled)
        rows = (
            FoodEntry.objects.filter(date__gte=week_ago)
            .values("date")
            .annotate(calories=Sum("calories"), protein=Sum("protein_g"))
            .order_by("date")
        )
        by_date = {r["date"]: r for r in rows}
        calories_7d = []
        for i in range(7):
            d = week_ago + timedelta(days=i)
            r = by_date.get(d, {})
            calories_7d.append(
                {
                    "date": d.isoformat(),
                    "label": d.strftime("%a"),
                    "calories": round(r.get("calories") or 0),
                    "protein_g": round(r.get("protein") or 0, 1),
                }
            )

        latest = BodyComp.objects.order_by("-date").first()
        baseline = BodyComp.objects.order_by("date").first()
        weight_delta = round(latest.weight_lb - baseline.weight_lb, 1) if latest and baseline else None
        bf_delta = (
            round(latest.body_fat_pct - baseline.body_fat_pct, 1)
            if latest and baseline and latest.body_fat_pct is not None and baseline.body_fat_pct is not None
            else None
        )

        week_workouts = WorkoutSet.objects.filter(date__gte=week_ago)
        volume = week_workouts.aggregate(v=Sum(F("weight") * F("reps") * F("sets")))["v"] or 0
        distinct_days = week_workouts.values("date").distinct().count()

        return Response(
            {
                "today": {
                    "calories": round(FoodEntry.objects.filter(date=today).aggregate(c=Sum("calories"))["c"] or 0),
                    "protein_g": round(FoodEntry.objects.filter(date=today).aggregate(p=Sum("protein_g"))["p"] or 0, 1),
                    "calorie_target": settings.CALORIE_TARGET,
                    "protein_target": settings.PROTEIN_TARGET,
                },
                "calories_7d": calories_7d,
                "bodycomp_latest": BodyCompSerializer(latest).data if latest else None,
                "bodycomp_baseline": BodyCompSerializer(baseline).data if baseline else None,
                "weight_delta": weight_delta,
                "bf_delta": bf_delta,
                "workouts_7d": {
                    "entries": week_workouts.count(),
                    "distinct_days": distinct_days,
                    "volume_lbs": round(volume),
                },
            }
        )


class ExportView(APIView):
    """Export all data as a JSON fixture (Django ``dumpdata`` format).

    Lossless: includes exercises, routines (+routine exercises), workouts,
    food, and body comp. Round-trips with ``ImportView`` and with the
    ``backup/restore.sh`` scripts, which use the same format.
    """

    def get(self, request):
        fd, path = tempfile.mkstemp(suffix=".json", prefix="fit-export-")
        try:
            call_command(
                "dumpdata",
                "api.exercise",
                "api.routine",
                "api.routineexercise",
                "api.workoutset",
                "api.foodentry",
                "api.bodycomp",
                indent=2,
                output=path,
            )
            with open(path, "r") as fh:
                body = fh.read()
        finally:
            try:
                os.unlink(path)
            except OSError:
                pass
        stamp = date.today().strftime("%Y%m%d-%H%M%S")
        response = HttpResponse(body, content_type="application/json")
        response["Content-Disposition"] = f'attachment; filename="fitness-{stamp}.json"'
        return response


class ImportView(APIView):
    """Import a JSON fixture (same format as ``ExportView``).

    Uses Django ``loaddata``: rows whose primary key already exist are
    *replaced* (overlapping data points), and new rows are added.
    Accepts the fixture either as a JSON body (``{"fixture": [...]}`` or a
    bare list) or as a raw JSON array body.
    """

    def post(self, request):
        payload = request.data

        # Accept a bare list, or an object wrapping the fixture list.
        if isinstance(payload, dict):
            fixture = payload.get("fixture", payload)
        else:
            fixture = payload

        # Serialize to a temp file for ``loaddata``.
        if not isinstance(fixture, list):
            return Response(
                {"error": "Expected a JSON fixture (list of objects) or {\"fixture\": [...]}"},
                status=400,
            )

        fd, path = tempfile.mkstemp(suffix=".json", prefix="fit-import-")
        try:
            with os.fdopen(fd, "w") as fh:
                json.dump(fixture, fh)
            out = io.StringIO()
            call_command("loaddata", path, stdout=out, ignorenonexistent=False)
        except Exception as exc:  # noqa: BLE001 - surface a clean 400 to the client
            return Response({"error": f"Import failed: {exc}"}, status=400)
        finally:
            try:
                os.unlink(path)
            except OSError:
                pass

        counts = {
            "exercises": Exercise.objects.count(),
            "routines": Routine.objects.count(),
            "workouts": WorkoutSet.objects.count(),
            "food": FoodEntry.objects.count(),
            "bodycomp": BodyComp.objects.count(),
        }
        return Response(
            {
                "imported": out.getvalue().strip(),
                "counts": counts,
                "message": "Import complete. Overlapping entries (same ID) were replaced.",
            }
        )

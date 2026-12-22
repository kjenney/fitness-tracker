import json
from datetime import date, timedelta

from rest_framework.test import APITestCase

from .models import BodyComp, Exercise, FoodEntry, Routine, RoutineExercise, WorkoutSet


class ExerciseCrudTests(APITestCase):
    def test_create(self):
        res = self.client.post("/api/exercises/", {"name": "Dumbbell curl"}, format="json")
        self.assertEqual(res.status_code, 201)
        self.assertEqual(Exercise.objects.filter(name="Dumbbell curl").count(), 1)

    def test_create_with_url(self):
        res = self.client.post(
            "/api/exercises/",
            {"name": "Dumbbell curl", "url": "https://exrx.com/db/1"},
            format="json",
        )
        self.assertEqual(res.status_code, 201)
        ex = Exercise.objects.get(name="Dumbbell curl")
        self.assertEqual(ex.url, "https://exrx.com/db/1")

    def test_create_duplicate_rejected(self):
        Exercise.objects.create(name="Dumbbell curl")
        res = self.client.post("/api/exercises/", {"name": "Dumbbell curl"}, format="json")
        self.assertEqual(res.status_code, 400)
        self.assertIn("name", res.json())

    def test_create_missing_name_rejected(self):
        res = self.client.post("/api/exercises/", {}, format="json")
        self.assertEqual(res.status_code, 400)

    def test_update(self):
        ex = Exercise.objects.create(name="Dumbbell curl")
        res = self.client.patch(f"/api/exercises/{ex.id}/", {"name": "Incline dumbbell curl"}, format="json")
        self.assertEqual(res.status_code, 200)
        ex.refresh_from_db()
        self.assertEqual(ex.name, "Incline dumbbell curl")

    def test_update_duplicate_rejected(self):
        ex = Exercise.objects.create(name="Dumbbell curl")
        Exercise.objects.create(name="Incline dumbbell curl")
        res = self.client.patch(f"/api/exercises/{ex.id}/", {"name": "Incline dumbbell curl"}, format="json")
        self.assertEqual(res.status_code, 400)

    def test_delete(self):
        ex = Exercise.objects.create(name="Dumbbell curl")
        res = self.client.delete(f"/api/exercises/{ex.id}/")
        self.assertEqual(res.status_code, 204)
        self.assertEqual(Exercise.objects.count(), 0)

    def test_list_still_works(self):
        Exercise.objects.create(name="Dumbbell curl")
        res = self.client.get("/api/exercises/")
        self.assertEqual(res.status_code, 200)
        self.assertEqual(res.json(), [{"id": res.json()[0]["id"], "name": "Dumbbell curl", "url": ""}])


class WorkoutListTests(APITestCase):
    def setUp(self):
        self.today = date.today()
        self.yesterday = self.today - timedelta(days=1)
        WorkoutSet.objects.create(date=self.today, exercise="Bench press", weight=135, reps=8)
        WorkoutSet.objects.create(date=self.yesterday, exercise="Squat", weight=225, reps=5)

    def test_list_filters_by_date(self):
        res = self.client.get("/api/workouts/", {"date": self.yesterday.isoformat()})
        self.assertEqual(res.status_code, 200)
        self.assertEqual(len(res.json()), 1)
        self.assertEqual(res.json()[0]["exercise"], "Squat")

    def test_list_without_date_returns_all(self):
        res = self.client.get("/api/workouts/")
        self.assertEqual(res.status_code, 200)
        self.assertEqual(len(res.json()), 2)

    def test_list_invalid_date_returns_empty(self):
        res = self.client.get("/api/workouts/", {"date": "not-a-date"})
        self.assertEqual(res.status_code, 200)
        self.assertEqual(res.json(), [])


class ExportImportTests(APITestCase):
    def setUp(self):
        # A small, deterministic dataset covering every exported model.
        self.ex = Exercise.objects.create(name="Bench press", url="https://exrx.com/db/1")
        self.routine = Routine.objects.create(name="Day 1")
        RoutineExercise.objects.create(routine=self.routine, exercise=self.ex, weight=135, reps=8, sets=4)
        self.workout = WorkoutSet.objects.create(date=date.today(), exercise="Bench press", weight=135, reps=8, sets=4)
        self.food = FoodEntry.objects.create(date=date.today(), name="Chicken", calories=500, protein_g=50, meal_slot="lunch")
        self.bcomp = BodyComp.objects.create(date=date.today(), weight_lb=230.0, body_fat_pct=44.0)

    def _export(self):
        res = self.client.get("/api/import-export/export/")
        self.assertEqual(res.status_code, 200)
        self.assertEqual(res["Content-Type"], "application/json")
        self.assertIn("attachment", res["Content-Disposition"])
        return json.loads(res.content)

    def test_export_returns_fixture_covering_all_models(self):
        fixture = self._export()
        self.assertIsInstance(fixture, list)
        models = {obj["model"] for obj in fixture}
        for expected in (
            "api.exercise",
            "api.routine",
            "api.routineexercise",
            "api.workoutset",
            "api.foodentry",
            "api.bodycomp",
        ):
            self.assertIn(expected, models)

    def test_export_round_trips_into_fresh_db(self):
        fixture = self._export()
        # Wipe (children before PROTECT parents), then re-import into the
        # (now empty) DB.
        RoutineExercise.objects.all().delete()
        Routine.objects.all().delete()
        WorkoutSet.objects.all().delete()
        FoodEntry.objects.all().delete()
        BodyComp.objects.all().delete()
        Exercise.objects.all().delete()
        res = self.client.post("/api/import-export/import/", fixture, format="json")
        self.assertEqual(res.status_code, 200)
        self.assertEqual(Exercise.objects.count(), 1)
        self.assertEqual(Routine.objects.count(), 1)
        self.assertEqual(RoutineExercise.objects.count(), 1)
        self.assertEqual(WorkoutSet.objects.count(), 1)
        self.assertEqual(FoodEntry.objects.count(), 1)
        self.assertEqual(BodyComp.objects.count(), 1)
        self.assertEqual(WorkoutSet.objects.first().exercise, "Bench press")

    def test_import_replaces_overlapping_data_points(self):
        # Modify the existing workout, then export. The export carries the
        # new values; re-importing must REPLACE the row (same pk), not dup.
        self.workout.weight = 185
        self.workout.notes = "PR"
        self.workout.save()
        fixture = self._export()
        # Reset the DB row to a DIFFERENT value, then import the fixture.
        self.workout.weight = 99
        self.workout.notes = ""
        self.workout.save()
        res = self.client.post("/api/import-export/import/", fixture, format="json")
        self.assertEqual(res.status_code, 200)
        self.assertEqual(WorkoutSet.objects.count(), 1)  # replaced, not duplicated
        self.assertEqual(WorkoutSet.objects.first().weight, 185)  # import wins
        self.assertEqual(WorkoutSet.objects.first().notes, "PR")

    def test_import_adds_new_rows_and_keeps_existing(self):
        # A fixture that has an exercise id we DON'T have locally must be
        # added alongside existing rows.
        fixture = self._export()
        fixture.append(
            {
                "model": "api.exercise",
                "pk": 999,
                "fields": {"name": "New exercise", "url": ""},
            }
        )
        res = self.client.post("/api/import-export/import/", fixture, format="json")
        self.assertEqual(res.status_code, 200)
        self.assertEqual(Exercise.objects.count(), 2)
        self.assertTrue(Exercise.objects.filter(name="New exercise").exists())
        self.assertTrue(Exercise.objects.filter(name="Bench press").exists())

    def test_import_rejects_non_fixture(self):
        res = self.client.post("/api/import-export/import/", {"foo": "bar"}, format="json")
        self.assertEqual(res.status_code, 400)
        self.assertIn("error", res.json())


class RoutinePopulateTests(APITestCase):
    def setUp(self):
        self.today = date.today()
        self.bench = Exercise.objects.create(name="Bench press")
        self.squat = Exercise.objects.create(name="Squat")
        self.routine = Routine.objects.create(name="Push Day")
        RoutineExercise.objects.create(routine=self.routine, exercise=self.bench, weight=135, reps=8, sets=3, notes="warm up")
        RoutineExercise.objects.create(routine=self.routine, exercise=self.squat, weight=225, reps=5, sets=5)

    def _populate(self, routine_id, **body):
        return self.client.post(f"/api/routines/{routine_id}/populate/", body or {}, format="json")

    def test_populate_creates_entries_with_routine_defaults(self):
        res = self._populate(self.routine.id, date=self.today.isoformat())
        self.assertEqual(res.status_code, 201)
        data = res.json()
        self.assertEqual(data["date"], self.today.isoformat())
        self.assertEqual(len(data["created"]), 2)
        self.assertEqual(data["skipped"], [])

        entries = WorkoutSet.objects.filter(date=self.today)
        self.assertEqual(entries.count(), 2)
        bench = entries.get(exercise="Bench press")
        self.assertEqual(bench.weight, 135)
        self.assertEqual(bench.reps, 8)
        self.assertEqual(bench.sets, 3)
        self.assertEqual(bench.notes, "warm up")
        squat = entries.get(exercise="Squat")
        self.assertEqual(squat.weight, 225)
        self.assertEqual(squat.sets, 5)

    def test_populate_defaults_to_today(self):
        res = self._populate(self.routine.id)
        self.assertEqual(res.status_code, 201)
        self.assertTrue(WorkoutSet.objects.filter(date=self.today).exists())

    def test_populate_skips_exercises_already_logged_that_day(self):
        WorkoutSet.objects.create(date=self.today, exercise="Bench press", weight=185, reps=5, sets=1)
        res = self._populate(self.routine.id, date=self.today.isoformat())
        self.assertEqual(res.status_code, 201)
        data = res.json()
        self.assertEqual(data["skipped"], ["Bench press"])
        self.assertEqual([e["exercise"] for e in data["created"]], ["Squat"])
        # The existing entry is untouched; no duplicate Bench press row.
        self.assertEqual(WorkoutSet.objects.filter(date=self.today, exercise="Bench press").count(), 1)
        self.assertEqual(WorkoutSet.objects.filter(date=self.today, exercise="Bench press").first().weight, 185)

    def test_populate_is_idempotent(self):
        first = self._populate(self.routine.id, date=self.today.isoformat())
        self.assertEqual(len(first.json()["created"]), 2)
        second = self._populate(self.routine.id, date=self.today.isoformat())
        self.assertEqual(second.json()["created"], [])
        self.assertEqual(sorted(second.json()["skipped"]), ["Bench press", "Squat"])
        self.assertEqual(WorkoutSet.objects.filter(date=self.today).count(), 2)

    def test_populate_empty_routine_creates_nothing(self):
        empty = Routine.objects.create(name="Empty")
        res = self._populate(empty.id, date=self.today.isoformat())
        self.assertEqual(res.status_code, 201)
        self.assertEqual(res.json()["created"], [])
        self.assertEqual(WorkoutSet.objects.count(), 0)

    def test_populate_invalid_date_rejected(self):
        res = self._populate(self.routine.id, date="not-a-date")
        self.assertEqual(res.status_code, 400)
        self.assertIn("error", res.json())

    def test_populate_missing_routine_404(self):
        res = self._populate(9999, date=self.today.isoformat())
        self.assertEqual(res.status_code, 404)


class RoutineDuplicateExerciseTests(APITestCase):
    """A routine may list the same exercise more than once — e.g. band curls
    at two different default weights. The Routines edit/add UI used to reject
    that on save; the API must accept it on both create and update."""

    def setUp(self):
        self.band_curl = Exercise.objects.create(name="Exercise Band Curl")

    def _duplicate_rows(self):
        return [
            {"exercise": self.band_curl.id, "weight": 30, "reps": 12, "sets": 3, "notes": ""},
            {"exercise": self.band_curl.id, "weight": 40, "reps": 10, "sets": 3, "notes": ""},
        ]

    def test_create_keeps_same_exercise_in_two_rows(self):
        res = self.client.post(
            "/api/routines/", {"name": "Arm Day", "exercises": self._duplicate_rows()}, format="json"
        )
        self.assertEqual(res.status_code, 201)
        routine = Routine.objects.get(name="Arm Day")
        self.assertEqual(routine.exercises.count(), 2)
        # Ordered by id: the rows keep their distinct default weights.
        self.assertEqual([rex.weight for rex in routine.exercises.all()], [30, 40])

    def test_patch_keeps_same_exercise_in_two_rows(self):
        routine = Routine.objects.create(name="Arm Day")
        RoutineExercise.objects.create(routine=routine, exercise=self.band_curl, weight=30, reps=12, sets=3)
        RoutineExercise.objects.create(routine=routine, exercise=self.band_curl, weight=40, reps=10, sets=3)

        # The edit form sends every row back with its id (new rows: id None).
        payload = {
            "name": "Arm Day",
            "exercises": [
                {"id": rex.id, "exercise": self.band_curl.id, "weight": rex.weight, "reps": rex.reps, "sets": rex.sets, "notes": rex.notes}
                for rex in routine.exercises.all()
            ],
        }
        payload["exercises"][1]["weight"] = 45  # tweak the second row's default
        ids_before = {rex.id for rex in routine.exercises.all()}

        res = self.client.patch(f"/api/routines/{routine.id}/", payload, format="json")
        self.assertEqual(res.status_code, 200)
        routine.refresh_from_db()
        rows = list(routine.exercises.all())  # ordered by id
        self.assertEqual(len(rows), 2)
        self.assertEqual([rex.weight for rex in rows], [30, 45])
        # Existing rows are updated in place — their ids must not churn.
        self.assertEqual({rex.id for rex in rows}, ids_before)


class RoutinePopulateDuplicateTests(APITestCase):
    """Populate must materialize EVERY routine row — including a repeated
    exercise (band work at two default weights). The old within-routine guard
    dropped the second row and mislabeled it "skipped: already logged"."""

    def setUp(self):
        self.today = date.today()
        self.band_curl = Exercise.objects.create(name="Exercise Band Curl")
        self.routine = Routine.objects.create(name="Arm Day")
        RoutineExercise.objects.create(routine=self.routine, exercise=self.band_curl, weight=30, reps=12, sets=3, notes="light")
        RoutineExercise.objects.create(routine=self.routine, exercise=self.band_curl, weight=40, reps=10, sets=3, notes="heavy")

    def _populate(self, **body):
        return self.client.post(f"/api/routines/{self.routine.id}/populate/", body or {}, format="json")

    def test_populate_creates_one_entry_per_row_with_its_own_defaults(self):
        res = self._populate(date=self.today.isoformat())
        self.assertEqual(res.status_code, 201)
        data = res.json()
        self.assertEqual(len(data["created"]), 2)
        self.assertEqual(data["skipped"], [])
        entries = list(WorkoutSet.objects.filter(date=self.today).order_by("id"))
        self.assertEqual([(e.exercise, e.weight, e.notes) for e in entries], [
            ("Exercise Band Curl", 30, "light"),
            ("Exercise Band Curl", 40, "heavy"),
        ])

    def test_populate_of_duplicate_routine_stays_idempotent(self):
        first = self._populate(date=self.today.isoformat())
        self.assertEqual(len(first.json()["created"]), 2)
        second = self._populate(date=self.today.isoformat())
        self.assertEqual(second.json()["created"], [])
        self.assertEqual(sorted(second.json()["skipped"]), ["Exercise Band Curl", "Exercise Band Curl"])
        self.assertEqual(WorkoutSet.objects.filter(date=self.today).count(), 2)

    def test_exercise_logged_before_populate_skips_every_row_by_name(self):
        # Name-based skip (existing design): one manual band-curl log covers
        # the exercise, so both routine rows are skipped.
        WorkoutSet.objects.create(date=self.today, exercise="Exercise Band Curl", weight=50, reps=8, sets=1)
        res = self._populate(date=self.today.isoformat())
        data = res.json()
        self.assertEqual(data["created"], [])
        self.assertEqual(sorted(data["skipped"]), ["Exercise Band Curl", "Exercise Band Curl"])
        self.assertEqual(WorkoutSet.objects.filter(date=self.today).count(), 1)


class WorkoutToRoutineTests(APITestCase):
    def setUp(self):
        self.today = date.today()
        WorkoutSet.objects.create(date=self.today, exercise="Bench press", weight=135, reps=8, sets=3, notes="felt good")
        WorkoutSet.objects.create(date=self.today, exercise="Bench press", weight=145, reps=5, sets=1)
        WorkoutSet.objects.create(date=self.today, exercise="Squat", weight=225, reps=5, sets=5)

    def test_creates_routine_with_exercise_links(self):
        res = self.client.post(
            "/api/workouts/to-routine/", {"name": "Day 1", "date": self.today.isoformat()}, format="json"
        )
        self.assertEqual(res.status_code, 201)
        routine = Routine.objects.get(name="Day 1")
        exercises = {rex.exercise.name: rex for rex in routine.exercises.select_related("exercise")}
        self.assertEqual(set(exercises), {"Bench press", "Squat"})
        # Most recent set wins as the default (Bench press: 145x5x1, no notes).
        bench = exercises["Bench press"]
        self.assertEqual(bench.weight, 145)
        self.assertEqual(bench.reps, 5)
        self.assertEqual(bench.sets, 1)
        self.assertEqual(bench.notes, "")

    def test_creates_missing_exercise_rows(self):
        # "Bench press"/"Squat" are free-text log entries; the Exercise
        # library is empty, so the endpoint must create the rows.
        self.assertEqual(Exercise.objects.count(), 0)
        res = self.client.post(
            "/api/workouts/to-routine/", {"name": "Day 1", "date": self.today.isoformat()}, format="json"
        )
        self.assertEqual(res.status_code, 201)
        self.assertEqual(Exercise.objects.count(), 2)

    def test_duplicate_name_rejected(self):
        Routine.objects.create(name="Day 1")
        res = self.client.post(
            "/api/workouts/to-routine/", {"name": "Day 1", "date": self.today.isoformat()}, format="json"
        )
        self.assertEqual(res.status_code, 400)
        self.assertIn("error", res.json())

    def test_no_workouts_for_date_404(self):
        res = self.client.post(
            "/api/workouts/to-routine/", {"name": "Day 1", "date": "2020-01-01"}, format="json"
        )
        self.assertEqual(res.status_code, 404)
        self.assertEqual(Routine.objects.count(), 0)

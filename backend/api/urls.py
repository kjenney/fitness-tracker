from django.urls import path
from rest_framework.routers import DefaultRouter

from .views import (
    BodyCompViewSet,
    ExerciseViewSet,
    ExportView,
    FoodViewSet,
    ImportView,
    RoutinePopulateView,
    RoutineViewSet,
    SummaryView,
    WorkoutToRoutineView,
    WorkoutViewSet,
)

router = DefaultRouter()
router.register("exercises", ExerciseViewSet, basename="exercise")
router.register("workouts", WorkoutViewSet, basename="workout")
router.register("food", FoodViewSet, basename="food")
router.register("bodycomp", BodyCompViewSet, basename="bodycomp")
router.register("routines", RoutineViewSet, basename="routine")

urlpatterns = [
    path("summary/", SummaryView.as_view(), name="summary"),
    path("workouts/to-routine/", WorkoutToRoutineView.as_view(), name="workouts-to-routine"),
    path("routines/<int:pk>/populate/", RoutinePopulateView.as_view(), name="routine-populate"),
    path("import-export/export/", ExportView.as_view(), name="data-export"),
    path("import-export/import/", ImportView.as_view(), name="data-import"),
] + router.urls

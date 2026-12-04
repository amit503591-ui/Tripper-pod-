package com.example.domain.model

enum class SavedPlaceSlot(val displayName: String) {
    HOME("Home"),
    WORK("Work"),
    FUEL("Fuel"),
    FAVORITE("Favorite")
}

data class SavedPlace(
    val id: String,
    val label: String,
    val slot: SavedPlaceSlot,
    val subtitle: String,
    val latitude: Double,
    val longitude: Double
)

data class MaintenanceTask(
    val id: String,
    val name: String,
    val intervalKm: Int,
    val lastServicedOdometerKm: Double,
    val notes: String = ""
) {
    fun distanceSinceServiceKm(currentOdometerKm: Double): Double =
        (currentOdometerKm - lastServicedOdometerKm).coerceAtLeast(0.0)

    fun remainingKm(currentOdometerKm: Double): Double =
        intervalKm.toDouble() - distanceSinceServiceKm(currentOdometerKm)

    fun progressFraction(currentOdometerKm: Double): Float {
        if (intervalKm <= 0) return 1f
        return (distanceSinceServiceKm(currentOdometerKm) / intervalKm.toDouble())
            .toFloat()
            .coerceIn(0f, 1f)
    }

    fun isOverdue(currentOdometerKm: Double): Boolean =
        remainingKm(currentOdometerKm) <= 0.0

    fun isDueSoon(currentOdometerKm: Double): Boolean {
        val rem = remainingKm(currentOdometerKm)
        val threshold = (intervalKm * 0.15).coerceIn(50.0, 300.0)
        return rem > 0.0 && rem <= threshold
    }
}

fun defaultMaintenanceTasks(): List<MaintenanceTask> = listOf(
    MaintenanceTask(
        id = "chain_lube",
        name = "Chain Clean & Lube",
        intervalKm = 500,
        lastServicedOdometerKm = 0.0,
        notes = "Clean, tension check & lubricate drive chain"
    ),
    MaintenanceTask(
        id = "tire_pressure",
        name = "Tire Pressure Check",
        intervalKm = 1000,
        lastServicedOdometerKm = 0.0,
        notes = "Verify cold PSI for solo or pillion touring"
    ),
    MaintenanceTask(
        id = "engine_oil",
        name = "Engine Oil & Filter",
        intervalKm = 5000,
        lastServicedOdometerKm = 0.0,
        notes = "Recommended periodic oil & filter service"
    ),
    MaintenanceTask(
        id = "brakes_air",
        name = "Air Filter & Brake Pads",
        intervalKm = 10000,
        lastServicedOdometerKm = 0.0,
        notes = "Inspect pad thickness, fluid level & air filter"
    )
)

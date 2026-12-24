package net.mypapit.yellowroom.core

/**
 * One maze. [straight] is the chance that a corridor keeps its direction, [braid] the share of leftover
 * walls knocked through into loops, [lit] the share of light fittings present, [dead] the share that have failed.
 */
class LevelSpec(
    val number: Int, val name: String, val seed: Int, val size: Int, val marks: Int,
    val braid: Double, val straight: Double, val lit: Double, val dead: Double,
    val hopSpeed: Float, val firstHaunt: Float, val hauntGap: Float,
    val tint: Int, val hallNames: List<String>,
    val washrooms: Int = 0, val spawnX: Int = size / 2, val spawnZ: Int = size / 2,
)

object Levels {
    val all = listOf(
        LevelSpec(1, "Induction", 12, 7, 1, .10, .30, .95, .00, 1.10f, 70f, 60f, 0xFFFFFF, listOf("RECEPTION"), spawnX = 0, spawnZ = 6),
        LevelSpec(2, "Probation", 77, 11, 2, .15, .30, .85, .06, 1.25f, 45f, 48f, 0xFAF6E6, listOf("INTERVIEWS", "PERSONNEL"), washrooms = 1, spawnX = 5, spawnZ = 10),
        LevelSpec(3, "Maintenance Wing", 2080, 25, 3, .20, .00, .72, .06, 1.45f, 38f, 42f, 0xFFFFFF, listOf("ACCOUNTS", "RECEPTION", "ARCHIVES"), washrooms = 2),
        LevelSpec(4, "Night Shift", 733, 25, 3, .16, .20, .56, .16, 1.65f, 34f, 40f, 0xE6E4D2, listOf("SWITCHBOARD", "PANTRY", "GUARD POST"), washrooms = 2),
        LevelSpec(5, "Long Service", 1957, 25, 4, .08, .75, .60, .14, 1.80f, 32f, 38f, 0xF6E3BE, listOf("PAYROLL", "PENSIONS", "TRAINING", "CANTEEN"), washrooms = 2),
        LevelSpec(6, "Damp Course", 6021, 25, 4, .15, .30, .50, .22, 1.95f, 30f, 35f, 0xD3DCBE, listOf("LAUNDRY", "PUMP ROOM", "TANK ROOM", "BOILER"), washrooms = 5),
        LevelSpec(7, "Records", 8807, 27, 4, .07, .10, .52, .20, 2.10f, 28f, 32f, 0xE0CFA6, listOf("INDEX", "MICROFILM", "REGISTRY", "STACKS"), washrooms = 3),
        LevelSpec(8, "Brownout", 911, 29, 5, .18, .35, .34, .34, 2.30f, 25f, 29f, 0xD8CCAE, listOf("SUBSTATION", "WORKSHOP", "BATTERY ROOM", "STORES", "CONTROL"), washrooms = 3),
        LevelSpec(9, "Overtime", 1313, 31, 5, .10, .55, .42, .28, 2.45f, 22f, 26f, 0xDCC7A0, listOf("AUDIT", "LEGAL", "CLAIMS", "DESPATCH", "DIRECTORS"), washrooms = 4),
        LevelSpec(10, "The Yellowroom", 41, 33, 5, .14, .25, .30, .38, 2.65f, 20f, 22f, 0xCDB98A, listOf("ROOM I", "ROOM II", "ROOM III", "ROOM IV", "ROOM V"), washrooms = 4),
    )
}

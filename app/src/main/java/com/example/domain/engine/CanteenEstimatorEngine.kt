package com.example.domain.engine

import kotlin.math.roundToInt

enum class CanteenStapleType(val labelZh: String, val kcalPerPortion: Double, val proteinG: Double, val carbsG: Double, val fatG: Double) {
    NONE("无主食", 0.0, 0.0, 0.0, 0.0),
    RICE_HALF("半碗米饭(约100g)", 116.0, 2.6, 25.9, 0.3),
    RICE_ONE("1碗米饭(约150g)", 174.0, 3.9, 38.8, 0.5),
    RICE_LARGE("大碗米饭(约220g)", 255.0, 5.7, 57.0, 0.7),
    NOODLES("面条/粉(1碗)", 280.0, 8.5, 56.0, 2.5),
    MANTOU("馒头(1个约100g)", 223.0, 7.0, 47.0, 1.1)
}

enum class CanteenProteinType(val labelZh: String, val kcalPerPortion: Double, val proteinG: Double, val carbsG: Double, val fatG: Double) {
    NONE("无主荤菜", 0.0, 0.0, 0.0, 0.0),
    POULTRY_LEAN("鸡鸭禽肉(约100g熟)", 165.0, 25.0, 1.0, 6.5),
    BEEF_LEAN("牛肉(约100g熟)", 180.0, 26.0, 1.0, 7.5),
    PORK_NORMAL("猪肉/排骨(约100g熟)", 250.0, 18.0, 2.0, 19.0),
    FISH_SEAFOOD("鱼虾海鲜(约100g熟)", 135.0, 22.0, 1.0, 4.5),
    EGG_TOFU("蛋类/豆制品(1份)", 140.0, 11.5, 4.0, 8.5)
}

enum class CanteenCookingStyle(val labelZh: String, val extraOilG: Double, val extraCarbsG: Double) {
    STEAM_BOIL("清蒸/水煮/白灼", 2.0, 0.0),
    STIR_FRY("普通家常炒", 10.0, 2.0),
    BRAISED("红烧/卤味/酱烧", 14.0, 8.0),
    DEEP_FRY("油炸/干锅/糖醋", 22.0, 14.0)
}

enum class CanteenOilLevel(val labelZh: String, val oilMultiplier: Double) {
    LIGHT("偏清淡(少油)", 0.65),
    MEDIUM("常规食堂油度", 1.0),
    HEAVY("重油/明油多", 1.55)
}

data class CanteenEstimateResult(
    val title: String,
    val caloriesKcal: Int,
    val proteinG: Int,
    val carbsG: Int,
    val fatG: Int,
    val uncertaintyRangeKcal: Pair<Int, Int>,
    val explanation: String
)

/**
 * Deterministic Canteen Meal Estimator (§4.4).
 * Explicitly surfaces uncertainty bounds (±15%) and lets the user edit final numbers before logging.
 */
object CanteenEstimatorEngine {

    fun estimate(
        staple: CanteenStapleType,
        protein: CanteenProteinType,
        proteinPortions: Double, // e.g., 0.5, 1.0, 1.5, 2.0
        vegPortions: Double, // 1 portion ≈ 150g cooked veg (~45 kcal, 3P, 6C, 1F)
        cookingStyle: CanteenCookingStyle,
        oilLevel: CanteenOilLevel
    ): CanteenEstimateResult {
        val pScale = proteinPortions.coerceIn(0.0, 4.0)
        val vScale = vegPortions.coerceIn(0.0, 4.0)

        val extraOilG = cookingStyle.extraOilG * oilLevel.oilMultiplier
        val extraOilKcal = extraOilG * 9.0
        val extraCarbsG = cookingStyle.extraCarbsG
        val extraCarbsKcal = extraCarbsG * 4.0

        val vegKcal = vScale * 45.0
        val vegP = vScale * 3.0
        val vegC = vScale * 6.0
        val vegF = vScale * 1.0

        val totalP = staple.proteinG + protein.proteinG * pScale + vegP
        val totalC = staple.carbsG + protein.carbsG * pScale + vegC + extraCarbsG
        val totalF = staple.fatG + protein.fatG * pScale + vegF + extraOilG
        val totalKcal = (staple.kcalPerPortion + protein.kcalPerPortion * pScale + vegKcal + extraOilKcal + extraCarbsKcal).roundToInt()

        val low = (totalKcal * 0.85).roundToInt()
        val high = (totalKcal * 1.15).roundToInt()

        val titleParts = listOfNotNull(
            staple.takeIf { it != CanteenStapleType.NONE }?.labelZh?.substringBefore("("),
            protein.takeIf { it != CanteenProteinType.NONE && pScale > 0.0 }?.labelZh?.substringBefore("("),
            if (vScale > 0.0) "蔬菜" else null
        )
        val title = if (titleParts.isEmpty()) "食堂估餐" else "食堂餐：${titleParts.joinToString("+")}"

        return CanteenEstimateResult(
            title = title,
            caloriesKcal = totalKcal,
            proteinG = totalP.roundToInt(),
            carbsG = totalC.roundToInt(),
            fatG = totalF.roundToInt(),
            uncertaintyRangeKcal = low to high,
            explanation = "按${cookingStyle.labelZh}/${oilLevel.labelZh}估算（附加烹调油约 ${extraOilG.roundToInt()}g）；食堂估餐存在约 ±15% 误差（区间 $low～$high kcal），保存前可直接修改数值。"
        )
    }
}

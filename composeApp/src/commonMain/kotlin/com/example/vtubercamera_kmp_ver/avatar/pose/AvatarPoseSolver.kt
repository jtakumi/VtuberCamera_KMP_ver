package com.example.vtubercamera_kmp_ver.avatar.pose

import com.example.vtubercamera_kmp_ver.avatar.mapping.VrmSpecVersion
import com.example.vtubercamera_kmp_ver.avatar.model.AvatarRigState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 顔トラッキングの姿勢を、VRM の骨ごとの回転へ配分する。プラットフォームに依存しない純粋な計算だけを持つ。
 *
 * 骨の重み、腕を下ろす角度、回転行列の組み立てを 1 か所にまとめ、各プラットフォームの renderer は
 * ここで決めた値を Filament の骨へ書くだけにする。
 */
object AvatarPoseSolver {
    const val HEAD_BONE_NAME: String = "head"
    const val NECK_BONE_NAME: String = "neck"
    const val CHEST_BONE_NAME: String = "chest"
    const val SPINE_BONE_NAME: String = "spine"
    const val LEFT_UPPER_ARM_BONE_NAME: String = "leftUpperArm"
    const val RIGHT_UPPER_ARM_BONE_NAME: String = "rightUpperArm"

    /** column-major 4x4 行列の要素数。 */
    const val MATRIX_SIZE: Int = 16

    // 体の揺れ（sway）を roll へ混ぜるときの割合。左右に揺れたとき、上体が少し傾いて見えるようにする。
    private const val SWAY_ROLL_FACTOR = 0.35f

    // T ポーズのまま表示しないよう、上腕を下ろす角度。左右で向きが逆になる。
    private const val RELAXED_LEFT_ARM_ROLL_DEGREES = -75f
    private const val RELAXED_RIGHT_ARM_ROLL_DEGREES = 75f

    // 頭の回転と体の揺れを、頭から背骨へどれだけ配るか。頭が回転の大半を持ち、体の揺れは胸と背骨が受ける。
    private val POSE_BONE_WEIGHTS = listOf(
        AvatarPoseBoneWeight(HEAD_BONE_NAME, rotationWeight = 0.82f, swayWeight = 0f),
        AvatarPoseBoneWeight(NECK_BONE_NAME, rotationWeight = 0.18f, swayWeight = 0.32f),
        AvatarPoseBoneWeight(CHEST_BONE_NAME, rotationWeight = 0f, swayWeight = 0.72f),
        AvatarPoseBoneWeight(SPINE_BONE_NAME, rotationWeight = 0f, swayWeight = 0.55f),
    )

    /**
     * モデルにある骨 [availableBones] に合わせて、頭・首・胸・背骨へ回転を配る重みを返す。
     *
     * 頭が無いモデルでは何も動かさないため空を返す。首などが無いときは、その骨が持つはずだった
     * 回転の重みを頭へ足し、頭の向きの合計が変わらないようにする。順番は頭・首・胸・背骨のまま保つ。
     */
    fun poseBoneWeights(availableBones: Set<String>): List<AvatarPoseBoneWeight> {
        val available = POSE_BONE_WEIGHTS.filter { it.boneName in availableBones }
        if (available.none { it.boneName == HEAD_BONE_NAME }) return emptyList()
        val missingRotationWeight = POSE_BONE_WEIGHTS
            .filterNot { it in available }
            .sumOf { it.rotationWeight.toDouble() }
            .toFloat()
        return available.map { weight ->
            if (weight.boneName == HEAD_BONE_NAME) {
                weight.copy(rotationWeight = weight.rotationWeight + missingRotationWeight)
            } else {
                weight
            }
        }
    }

    /**
     * 上腕を下ろす roll 角を返す。VRM 0.x は腕の向きが 1.0 と逆なので、符号を反転する。
     */
    fun relaxedArmRolls(specVersion: VrmSpecVersion): List<AvatarArmRoll> {
        val armRollSign = when (specVersion) {
            VrmSpecVersion.Vrm1 -> 1f
            VrmSpecVersion.Vrm0 -> -1f
        }
        return listOf(
            AvatarArmRoll(LEFT_UPPER_ARM_BONE_NAME, RELAXED_LEFT_ARM_ROLL_DEGREES * armRollSign),
            AvatarArmRoll(RIGHT_UPPER_ARM_BONE_NAME, RELAXED_RIGHT_ARM_ROLL_DEGREES * armRollSign),
        )
    }

    // 骨 [weight] に書く yaw（度）。[rig] は renderer の座標へ向きを合わせたあとの値を渡す。
    fun boneYawDegrees(rig: AvatarRigState, weight: AvatarPoseBoneWeight): Float =
        rig.headYawDegrees * weight.rotationWeight + rig.bodySwayDegrees * weight.swayWeight

    // 骨 [weight] に書く pitch（度）。体の前後の傾き（lean）も揺れの重みで混ぜる。
    fun bonePitchDegrees(rig: AvatarRigState, weight: AvatarPoseBoneWeight): Float =
        rig.headPitchDegrees * weight.rotationWeight + rig.bodyLeanDegrees * weight.swayWeight

    // 骨 [weight] に書く roll（度）。体の左右の揺れを少しだけ逆向きに混ぜる。
    fun boneRollDegrees(rig: AvatarRigState, weight: AvatarPoseBoneWeight): Float =
        rig.headRollDegrees * weight.rotationWeight -
            rig.bodySwayDegrees * weight.swayWeight * SWAY_ROLL_FACTOR

    /**
     * 骨 [weight] に書く回転を、column-major 行列として [destination] へ書き込む。
     *
     * [rig] は各プラットフォームが renderer の座標へ向きを合わせたあとの値を渡す。
     * Android と iOS はどちらもこの関数で骨の回転を求めるため、角度の混ぜ方が両者でずれない。
     */
    fun writeBoneRotationMatrix(
        rig: AvatarRigState,
        weight: AvatarPoseBoneWeight,
        destination: FloatArray,
    ) {
        writeRotationMatrix(
            yawDegrees = boneYawDegrees(rig, weight),
            pitchDegrees = bonePitchDegrees(rig, weight),
            rollDegrees = boneRollDegrees(rig, weight),
            destination = destination,
        )
    }

    /**
     * yaw → pitch → roll の合成回転を column-major 行列として [destination] へ書き込む。
     *
     * 描画ループで毎フレーム呼ぶため、中間行列を作らずに積を展開している。
     * [destination] は 16 要素すべてが上書きされるので、呼び出し側で初期化する必要はない。
     */
    fun writeRotationMatrix(
        yawDegrees: Float,
        pitchDegrees: Float,
        rollDegrees: Float,
        destination: FloatArray,
    ) {
        val yaw = yawDegrees.toDouble() * DEGREES_TO_RADIANS
        val pitch = pitchDegrees.toDouble() * DEGREES_TO_RADIANS
        val roll = rollDegrees.toDouble() * DEGREES_TO_RADIANS

        val cy = cos(yaw).toFloat()
        val sy = sin(yaw).toFloat()
        val cp = cos(pitch).toFloat()
        val sp = sin(pitch).toFloat()
        val cr = cos(roll).toFloat()
        val sr = sin(roll).toFloat()

        destination[0] = cy * cr + sy * sp * sr
        destination[1] = cp * sr
        destination[2] = -sy * cr + cy * sp * sr
        destination[3] = 0f
        destination[4] = -cy * sr + sy * sp * cr
        destination[5] = cp * cr
        destination[6] = sy * sr + cy * sp * cr
        destination[7] = 0f
        destination[8] = sy * cp
        destination[9] = -sp
        destination[10] = cy * cp
        destination[11] = 0f
        destination[12] = 0f
        destination[13] = 0f
        destination[14] = 0f
        destination[15] = 1f
    }

    private const val DEGREES_TO_RADIANS = PI / 180.0
}

/** 1 本の骨が、頭の回転 [rotationWeight] と体の揺れ [swayWeight] をどれだけ受け持つか。 */
data class AvatarPoseBoneWeight(
    val boneName: String,
    val rotationWeight: Float,
    val swayWeight: Float,
)

/** 腕を下ろすために、骨 [boneName] へ書く roll 角（度）。 */
data class AvatarArmRoll(
    val boneName: String,
    val rollDegrees: Float,
)

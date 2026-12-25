package com.example.vtubercamera_kmp_ver.avatar.pose

import com.example.vtubercamera_kmp_ver.avatar.mapping.VrmSpecVersion
import com.example.vtubercamera_kmp_ver.avatar.model.AvatarRigState
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AvatarPoseSolverTest {

    // 頭・首・胸・背骨がそろっているときは、決めた重みをそのまま使う。
    @Test
    fun poseBoneWeights_withAllBones_keepsDefinedWeightsInOrder() {
        val weights = AvatarPoseSolver.poseBoneWeights(setOf("spine", "chest", "neck", "head", "hips"))

        assertEquals(listOf("head", "neck", "chest", "spine"), weights.map { it.boneName })
        assertWeight(weights[0], rotation = 0.82f, sway = 0f)
        assertWeight(weights[1], rotation = 0.18f, sway = 0.32f)
        assertWeight(weights[2], rotation = 0f, sway = 0.72f)
        assertWeight(weights[3], rotation = 0f, sway = 0.55f)
    }

    // 首が無いときは、首が持つはずだった回転の重みを頭へ足す。
    @Test
    fun poseBoneWeights_withoutNeck_movesNeckRotationToHead() {
        val weights = AvatarPoseSolver.poseBoneWeights(setOf("head", "chest", "spine"))

        assertEquals(listOf("head", "chest", "spine"), weights.map { it.boneName })
        assertWeight(weights[0], rotation = 1f, sway = 0f)
    }

    // 頭が無いモデルは動かさない。
    @Test
    fun poseBoneWeights_withoutHead_returnsEmpty() {
        assertTrue(AvatarPoseSolver.poseBoneWeights(setOf("neck", "chest", "spine")).isEmpty())
    }

    // VRM 1.0 は左腕を -75 度、右腕を 75 度下ろす。
    @Test
    fun relaxedArmRolls_forVrm1_usesDefinedRolls() {
        val rolls = AvatarPoseSolver.relaxedArmRolls(VrmSpecVersion.Vrm1)

        assertEquals(
            listOf(AvatarArmRoll("leftUpperArm", -75f), AvatarArmRoll("rightUpperArm", 75f)),
            rolls,
        )
    }

    // VRM 0.x は腕の向きが逆なので符号を反転する。
    @Test
    fun relaxedArmRolls_forVrm0_flipsSigns() {
        val rolls = AvatarPoseSolver.relaxedArmRolls(VrmSpecVersion.Vrm0)

        assertEquals(
            listOf(AvatarArmRoll("leftUpperArm", 75f), AvatarArmRoll("rightUpperArm", -75f)),
            rolls,
        )
    }

    // 骨ごとの角度は、頭の回転と体の揺れを重みで混ぜ、roll には揺れを 0.35 倍で逆向きに足す。
    @Test
    fun boneAngles_mixHeadRotationAndBodySwayByWeight() {
        val rig = AvatarRigState(
            headYawDegrees = 10f,
            headPitchDegrees = -6f,
            headRollDegrees = 4f,
            bodySwayDegrees = 2f,
            bodyLeanDegrees = 3f,
        )
        val neck = AvatarPoseBoneWeight("neck", rotationWeight = 0.18f, swayWeight = 0.32f)

        assertClose(10f * 0.18f + 2f * 0.32f, AvatarPoseSolver.boneYawDegrees(rig, neck))
        assertClose(-6f * 0.18f + 3f * 0.32f, AvatarPoseSolver.bonePitchDegrees(rig, neck))
        assertClose(4f * 0.18f - 2f * 0.32f * 0.35f, AvatarPoseSolver.boneRollDegrees(rig, neck))
    }

    // 角度がすべて 0 なら単位行列になる。
    @Test
    fun writeRotationMatrix_withZeroAngles_writesIdentity() {
        val matrix = FloatArray(AvatarPoseSolver.MATRIX_SIZE) { 9f }

        AvatarPoseSolver.writeRotationMatrix(0f, 0f, 0f, matrix)

        val identity = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
        identity.forEachIndexed { index, expected -> assertClose(expected, matrix[index]) }
    }

    // yaw 90 度は Y 軸まわりの回転で、X 軸が -Z、Z 軸が +X を向く。
    @Test
    fun writeRotationMatrix_withYaw90_rotatesAroundYAxis() {
        val matrix = FloatArray(AvatarPoseSolver.MATRIX_SIZE)

        AvatarPoseSolver.writeRotationMatrix(90f, 0f, 0f, matrix)

        assertClose(0f, matrix[0])
        assertClose(-1f, matrix[2])
        assertClose(1f, matrix[5])
        assertClose(1f, matrix[8])
        assertClose(0f, matrix[10])
        assertClose(1f, matrix[15])
    }

    // 骨の回転行列は、骨ごとに混ぜた yaw・pitch・roll から作った行列と一致する。
    @Test
    fun writeBoneRotationMatrix_matchesMixedAngles() {
        val rig = AvatarRigState(
            headYawDegrees = 12f,
            headPitchDegrees = 5f,
            headRollDegrees = -7f,
            bodySwayDegrees = 3f,
            bodyLeanDegrees = -2f,
        )
        val weight = AvatarPoseBoneWeight("neck", rotationWeight = 0.18f, swayWeight = 0.32f)
        val expected = FloatArray(AvatarPoseSolver.MATRIX_SIZE)
        AvatarPoseSolver.writeRotationMatrix(
            AvatarPoseSolver.boneYawDegrees(rig, weight),
            AvatarPoseSolver.bonePitchDegrees(rig, weight),
            AvatarPoseSolver.boneRollDegrees(rig, weight),
            expected,
        )
        val actual = FloatArray(AvatarPoseSolver.MATRIX_SIZE)

        AvatarPoseSolver.writeBoneRotationMatrix(rig, weight, actual)

        expected.forEachIndexed { index, value -> assertClose(value, actual[index]) }
    }

    private fun assertWeight(weight: AvatarPoseBoneWeight, rotation: Float, sway: Float) {
        assertClose(rotation, weight.rotationWeight)
        assertClose(sway, weight.swayWeight)
    }

    private fun assertClose(expected: Float, actual: Float) {
        assertTrue(abs(expected - actual) < 0.0001f, "expected $expected but was $actual")
    }
}

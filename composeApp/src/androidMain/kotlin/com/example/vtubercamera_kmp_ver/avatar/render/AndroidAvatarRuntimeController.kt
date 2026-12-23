package com.example.vtubercamera_kmp_ver.avatar.render

import android.util.Log
import com.example.vtubercamera_kmp_ver.avatar.mapping.AvatarExpressionId
import com.example.vtubercamera_kmp_ver.avatar.mapping.VrmSpecVersion
import com.example.vtubercamera_kmp_ver.avatar.model.mirroredForAvatarRenderer
import com.example.vtubercamera_kmp_ver.avatar.pose.AvatarPoseBoneWeight
import com.example.vtubercamera_kmp_ver.avatar.pose.AvatarPoseSolver
import com.example.vtubercamera_kmp_ver.avatar.state.AvatarRenderState
import com.example.vtubercamera_kmp_ver.avatar.vrm.VrmRuntimeAssetDescriptor
import com.google.android.filament.Engine
import com.google.android.filament.gltfio.FilamentAsset

internal class AndroidAvatarRuntimeController private constructor(
    private val engine: Engine,
    private val specVersion: VrmSpecVersion,
    private val poseBindings: List<PoseBinding>,
    private val armPoseBindings: List<ArmPoseBinding>,
    private val morphTargets: Map<Int, FloatArray>,
    private val expressionBindings: List<ExpressionBinding>,
) {
    // 描画ループ内で毎フレーム行列を組み立てるため、確保済みバッファを使い回して GC 負荷を避ける。
    // apply / prepareFrame はいずれも Compose の main thread から呼ばれるので共有して問題ない。
    private val rotationScratch = FloatArray(MATRIX_SIZE)
    private val transformScratch = FloatArray(MATRIX_SIZE)

    init {
        // 脱力させた腕の姿勢は定数なので、毎フレーム計算せず生成時に一度だけ適用する。
        applyRelaxedArmPose()
    }

    fun apply(renderState: AvatarRenderState) {
        applyHeadPose(renderState)
        applyExpressions(renderState)
    }

    /**
     * 現在 rig に適用されている姿勢を診断用に読み戻す。
     *
     * TransformManager への JNI 読み出しと診断オブジェクト生成を伴うため、
     * 毎フレームではなくログ出力が実際に必要なタイミングでのみ呼ぶこと。
     */
    fun applicationTargets(): AvatarRenderApplicationResult {
        val transformManager = engine.transformManager
        val poseMatrices = poseBindings.map { binding ->
            val localTransform = transformManager.getTransform(
                binding.transformInstance,
                FloatArray(MATRIX_SIZE),
            )
            AvatarPoseBindingDiagnostic(
                boneName = binding.boneName,
                m00 = localTransform[0],
                m02 = localTransform[8],
                m20 = localTransform[2],
                m22 = localTransform[10],
            )
        }
        return AvatarRenderApplicationResult(
            poseBindingCount = poseBindings.size,
            expressionBindingCount = expressionBindings.size,
            morphTargetEntityCount = morphTargets.size,
            poseMatrices = poseMatrices,
        )
    }

    private fun applyHeadPose(renderState: AvatarRenderState) {
        if (poseBindings.isEmpty()) return
        val transformManager = engine.transformManager
        // Asset-root normalization aligns visual forward, but the humanoid-bone axes still
        // differ by VRM specification: 0.x reverses vertical movement and 1.0 horizontal
        // movement. Correct them immediately before writing the local bone rotations.
        val mirroredRig = renderState.rig.mirroredForAvatarRenderer(specVersion)
        // 描画ループ内のためイテレータを確保しない index ベースで回す。
        for (index in poseBindings.indices) {
            val binding = poseBindings[index]
            AvatarPoseSolver.writeRotationMatrix(
                yawDegrees = AvatarPoseSolver.boneYawDegrees(mirroredRig, binding.weight),
                pitchDegrees = AvatarPoseSolver.bonePitchDegrees(mirroredRig, binding.weight),
                rollDegrees = AvatarPoseSolver.boneRollDegrees(mirroredRig, binding.weight),
                destination = rotationScratch,
            )
            multiplyColumnMajor(
                left = binding.baseLocalTransform,
                right = rotationScratch,
                destination = transformScratch,
            )
            transformManager.setTransform(binding.transformInstance, transformScratch)
        }
    }

    /**
     * Keeps imported VRM avatars out of their bind/T-pose while tracking is active.
     *
     * 適用する角度は binding が持つ定数なので結果は不変であり、生成時の一度だけ呼べばよい。
     */
    private fun applyRelaxedArmPose() {
        if (armPoseBindings.isEmpty()) return
        val transformManager = engine.transformManager
        for (index in armPoseBindings.indices) {
            val binding = armPoseBindings[index]
            AvatarPoseSolver.writeRotationMatrix(
                yawDegrees = 0f,
                pitchDegrees = 0f,
                rollDegrees = binding.rollDegrees,
                destination = rotationScratch,
            )
            multiplyColumnMajor(
                left = binding.baseLocalTransform,
                right = rotationScratch,
                destination = transformScratch,
            )
            transformManager.setTransform(binding.transformInstance, transformScratch)
        }
    }

    private fun applyExpressions(renderState: AvatarRenderState) {
        if (morphTargets.isEmpty()) {
            return
        }

        morphTargets.values.forEach { weights ->
            weights.fill(0f)
        }

        expressionBindings.forEach { binding ->
            val expressionWeight = binding.weightProvider(renderState).coerceIn(0f, 1f)
            if (expressionWeight <= 0f) {
                return@forEach
            }
            binding.morphBinds.forEach { morphBind ->
                val weights = morphTargets[morphBind.entity] ?: return@forEach
                if (morphBind.morphTargetIndex in weights.indices) {
                    weights[morphBind.morphTargetIndex] =
                        (weights[morphBind.morphTargetIndex] + expressionWeight * morphBind.weight).coerceIn(0f, 1f)
                }
            }
        }

        val renderableManager = engine.renderableManager
        morphTargets.forEach { (entity, weights) ->
            val renderableInstance = renderableManager.getInstance(entity)
            if (renderableInstance != 0) {
                renderableManager.setMorphWeights(renderableInstance, weights, 0)
            }
        }
    }

    private data class PoseBinding(
        val boneName: String,
        val transformInstance: Int,
        val baseLocalTransform: FloatArray,
        val weight: AvatarPoseBoneWeight,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false

            other as PoseBinding

            if (transformInstance != other.transformInstance) return false
            if (weight != other.weight) return false
            if (boneName != other.boneName) return false
            if (!baseLocalTransform.contentEquals(other.baseLocalTransform)) return false

            return true
        }

        override fun hashCode(): Int {
            var result = transformInstance
            result = 31 * result + weight.hashCode()
            result = 31 * result + boneName.hashCode()
            result = 31 * result + baseLocalTransform.contentHashCode()
            return result
        }
    }

    private data class ArmPoseBinding(
        val transformInstance: Int,
        val baseLocalTransform: FloatArray,
        val rollDegrees: Float,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false

            other as ArmPoseBinding

            if (transformInstance != other.transformInstance) return false
            if (rollDegrees != other.rollDegrees) return false
            if (!baseLocalTransform.contentEquals(other.baseLocalTransform)) return false

            return true
        }

        override fun hashCode(): Int {
            var result = transformInstance
            result = 31 * result + rollDegrees.hashCode()
            result = 31 * result + baseLocalTransform.contentHashCode()
            return result
        }
    }

    private data class ExpressionBinding(
        val weightProvider: (AvatarRenderState) -> Float,
        val morphBinds: List<MorphBind>,
    )

    private data class MorphBind(
        val entity: Int,
        val morphTargetIndex: Int,
        val weight: Float,
    )

    companion object {
        fun create(
            engine: Engine,
            asset: FilamentAsset,
            runtimeDescriptor: VrmRuntimeAssetDescriptor,
        ): AndroidAvatarRuntimeController {
            val nodeEntityResolver = runtimeDescriptor.nodeEntityResolver(asset)
            val poseBindings = createPoseBindings(engine, runtimeDescriptor, nodeEntityResolver)
            val armPoseBindings = createArmPoseBindings(engine, runtimeDescriptor, nodeEntityResolver)
            logOrientationDiagnostics(
                engine = engine,
                asset = asset,
                runtimeDescriptor = runtimeDescriptor,
                nodeEntityResolver = nodeEntityResolver,
            )
            val morphTargets = createMorphTargets(engine, asset)
            val expressionBindings = createExpressionBindings(nodeEntityResolver, runtimeDescriptor)
            return AndroidAvatarRuntimeController(
                engine = engine,
                specVersion = runtimeDescriptor.specVersion,
                poseBindings = poseBindings,
                armPoseBindings = armPoseBindings,
                morphTargets = morphTargets,
                expressionBindings = expressionBindings,
            )
        }

        private fun createPoseBindings(
            engine: Engine,
            runtimeDescriptor: VrmRuntimeAssetDescriptor,
            nodeEntityResolver: (Int) -> Int?,
        ): List<PoseBinding> {
            val transformManager = engine.transformManager
            val nodes = runtimeDescriptor.humanoidBones.associate { it.boneName to it.nodeIndex }
            // Filament の entity が見つかる骨だけを使い、重みの配分は共通の AvatarPoseSolver に任せる。
            val availableBones = nodes.filterValues { nodeIndex -> nodeEntityResolver(nodeIndex) != null }.keys
            return AvatarPoseSolver.poseBoneWeights(availableBones).mapNotNull { weight ->
                val entity = nodes[weight.boneName]?.let(nodeEntityResolver) ?: return@mapNotNull null
                val transformInstance = transformManager.getInstance(entity)
                if (transformInstance == 0) return@mapNotNull null
                PoseBinding(
                    boneName = weight.boneName,
                    transformInstance = transformInstance,
                    baseLocalTransform = transformManager.getTransform(
                        transformInstance,
                        FloatArray(MATRIX_SIZE),
                    ).copyOf(),
                    weight = weight,
                )
            }
        }

        private fun createArmPoseBindings(
            engine: Engine,
            runtimeDescriptor: VrmRuntimeAssetDescriptor,
            nodeEntityResolver: (Int) -> Int?,
        ): List<ArmPoseBinding> {
            val transformManager = engine.transformManager
            val nodes = runtimeDescriptor.humanoidBones.associate { it.boneName to it.nodeIndex }
            return AvatarPoseSolver.relaxedArmRolls(runtimeDescriptor.specVersion).mapNotNull { spec ->
                val entity = nodes[spec.boneName]?.let(nodeEntityResolver) ?: return@mapNotNull null
                val transformInstance = transformManager.getInstance(entity)
                if (transformInstance == 0) return@mapNotNull null
                ArmPoseBinding(
                    transformInstance = transformInstance,
                    baseLocalTransform = transformManager.getTransform(
                        transformInstance,
                        FloatArray(MATRIX_SIZE),
                    ).copyOf(),
                    rollDegrees = spec.rollDegrees,
                )
            }
        }

        /**
         * Records the imported coordinate basis before this controller applies any tracking or
         * relaxed-arm rotations. This lets us distinguish an asset whose visual forward direction
         * is reversed from one whose individual arm bones use a different local axis.
         */
        private fun logOrientationDiagnostics(
            engine: Engine,
            asset: FilamentAsset,
            runtimeDescriptor: VrmRuntimeAssetDescriptor,
            nodeEntityResolver: (Int) -> Int?,
        ) {
            val transformManager = engine.transformManager
            val rootInstance = transformManager.getInstance(asset.root)
            val rootChildren = if (rootInstance == 0) {
                emptyList()
            } else {
                transformManager.getChildren(rootInstance, null).toList()
            }
            val nodes = runtimeDescriptor.humanoidBones.associate { it.boneName to it.nodeIndex }
            val inspectedBones = listOf(
                HEAD_BONE_NAME,
                LEFT_UPPER_ARM_BONE_NAME,
                RIGHT_UPPER_ARM_BONE_NAME,
            )
            val boneDiagnostics = inspectedBones.joinToString(separator = "; ") { boneName ->
                val entity = nodes[boneName]?.let(nodeEntityResolver)
                val transformInstance = entity?.let(transformManager::getInstance)
                if (transformInstance == null || transformInstance == 0) {
                    "$boneName=missing"
                } else {
                    val local = transformManager.getTransform(transformInstance, FloatArray(MATRIX_SIZE))
                    val world = transformManager.getWorldTransform(transformInstance, FloatArray(MATRIX_SIZE))
                    "$boneName(local=${local.basisLog()}, world=${world.basisLog()})"
                }
            }
            val rootDiagnostics = rootChildren.joinToString(separator = "; ") { entity ->
                val instance = transformManager.getInstance(entity)
                val world = if (instance == 0) null else {
                    transformManager.getWorldTransform(instance, FloatArray(MATRIX_SIZE))
                }
                "entity=$entity(world=${world?.basisLog() ?: "missing"})"
            }

            Log.d(
                AVATAR_ORIENTATION_LOG_TAG,
                "cameraExpectedForward=+Z; assetRootChildren=[$rootDiagnostics]; " +
                    "headWorldLocalPlusZ is the diagnostic forward axis; " +
                    "relaxedArmRolls=${AvatarPoseSolver.relaxedArmRolls(runtimeDescriptor.specVersion)
                        .joinToString(separator = ",") { "${it.boneName}:${it.rollDegrees}" }}; " +
                    "bones=[$boneDiagnostics]",
            )
        }

        private fun FloatArray.basisLog(): String =
            "x=(${this[0].format()},${this[1].format()},${this[2].format()})," +
                "y=(${this[4].format()},${this[5].format()},${this[6].format()})," +
                "z=(${this[8].format()},${this[9].format()},${this[10].format()})"

        private fun Float.format(): String = "%1$.2f".format(java.util.Locale.US, this)

        private fun createMorphTargets(
            engine: Engine,
            asset: FilamentAsset,
        ): Map<Int, FloatArray> {
            val renderableManager = engine.renderableManager
            val morphTargets = mutableMapOf<Int, FloatArray>()
            asset.renderableEntities.forEach { entity ->
                val renderableInstance = renderableManager.getInstance(entity)
                if (renderableInstance == 0) {
                    return@forEach
                }
                val morphTargetCount = renderableManager.getMorphTargetCount(renderableInstance)
                if (morphTargetCount > 0) {
                    morphTargets[entity] = FloatArray(morphTargetCount)
                }
            }
            return morphTargets
        }

        private fun createExpressionBindings(
            nodeEntityResolver: (Int) -> Int?,
            runtimeDescriptor: VrmRuntimeAssetDescriptor,
        ): List<ExpressionBinding> {
            return VrmMorphBindingResolver.resolve(
                runtimeDescriptor = runtimeDescriptor,
                nodeEntityResolver = nodeEntityResolver,
            ).mapNotNull { binding ->
                val weightProvider = when (binding.expressionId) {
                    AvatarExpressionId.BlinkLeft -> { state: AvatarRenderState -> state.expressions.leftEyeBlink }
                    AvatarExpressionId.BlinkRight -> { state: AvatarRenderState -> state.expressions.rightEyeBlink }
                    AvatarExpressionId.JawOpen -> { state: AvatarRenderState -> state.expressions.jawOpen }
                    AvatarExpressionId.Smile -> { state: AvatarRenderState -> state.expressions.mouthSmile }
                }
                ExpressionBinding(
                    weightProvider = weightProvider,
                    morphBinds = binding.morphBinds.map { bind ->
                        MorphBind(
                            entity = bind.entity,
                            morphTargetIndex = bind.morphTargetIndex,
                            weight = bind.weight,
                        )
                    },
                )
            }
        }

        /**
         * column-major 4x4 行列の積 `left * right` を [destination] へ書き込む。
         *
         * [destination] は書き込みながら [left] / [right] を読むため、これらと同じ配列を渡してはならない。
         */
        private fun multiplyColumnMajor(
            left: FloatArray,
            right: FloatArray,
            destination: FloatArray,
        ) {
            for (column in 0 until MATRIX_EDGE) {
                for (row in 0 until MATRIX_EDGE) {
                    var value = 0f
                    for (index in 0 until MATRIX_EDGE) {
                        value += left[index * MATRIX_EDGE + row] * right[column * MATRIX_EDGE + index]
                    }
                    destination[column * MATRIX_EDGE + row] = value
                }
            }
        }

        private const val HEAD_BONE_NAME = AvatarPoseSolver.HEAD_BONE_NAME
        private const val LEFT_UPPER_ARM_BONE_NAME = AvatarPoseSolver.LEFT_UPPER_ARM_BONE_NAME
        private const val RIGHT_UPPER_ARM_BONE_NAME = AvatarPoseSolver.RIGHT_UPPER_ARM_BONE_NAME
        private const val AVATAR_ORIENTATION_LOG_TAG = "AvatarOrientation"
        private const val MATRIX_EDGE = 4
        private const val MATRIX_SIZE = MATRIX_EDGE * MATRIX_EDGE

        private fun VrmRuntimeAssetDescriptor.nodeEntityResolver(
            asset: FilamentAsset,
        ): (Int) -> Int? = { nodeIndex ->
            nodeNames.getOrNull(nodeIndex)
                ?.let(asset::getEntitiesByName)
                ?.firstOrNull()
        }
    }
}

/** Summary of the rig targets that accepted a render-state update. */
internal data class AvatarRenderApplicationResult(
    val poseBindingCount: Int,
    val expressionBindingCount: Int,
    val morphTargetEntityCount: Int,
    val poseMatrices: List<AvatarPoseBindingDiagnostic>,
)

/** Read-back of the TransformManager matrix applied to a VRM humanoid joint. */
internal data class AvatarPoseBindingDiagnostic(
    val boneName: String,
    val m00: Float,
    val m02: Float,
    val m20: Float,
    val m22: Float,
)

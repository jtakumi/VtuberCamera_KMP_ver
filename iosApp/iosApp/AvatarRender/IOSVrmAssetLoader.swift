import ComposeApp
import Foundation

struct IOSAvatarAssetIdentity: Equatable {
    let assetId: Int64
    let contentHash: Int
}

/// The rig data the Filament renderer needs to bind head pose and expression morphs.
struct IOSVrmRuntimeRig {
    let specVersion: VrmRendererSpecVersion
    /// glTF node names indexed by node index, as published by the shared Compose layer.
    let nodeNames: [String]
    let humanoidBones: [VTCVrmHumanoidBone]
    let expressions: [VrmRendererExpressionDescriptor]
}

struct IOSVrmAssetPayload {
    let identity: IOSAvatarAssetIdentity
    let preview: IOSAvatarPreview
    let assetData: Data
    let rig: IOSVrmRuntimeRig
}

enum IOSVrmAssetLoader {
    /// Converts the shared Compose selection into a renderable avatar payload.
    static func loadAsset(from selection: IOSAvatarSelectionPayload) throws -> IOSVrmAssetPayload {
        let assetData = selection.assetBytes
        return IOSVrmAssetPayload(
            identity: IOSAvatarAssetIdentity(
                assetId: selection.assetId,
                contentHash: Int(selection.contentHash)
            ),
            preview: try IOSVrmAvatarParser.parse(fileName: selection.fileName, data: assetData),
            assetData: assetData,
            rig: parseRig(from: selection)
        )
    }

    /// Reads the VRM rig description. An empty rig is not fatal: the avatar still renders, it just
    /// does not respond to head tracking or expression channels.
    static func parseRig(from selection: IOSAvatarSelectionPayload) -> IOSVrmRuntimeRig {
        let humanoidBones = selection.humanoidBones
            .filter { !$0.boneName.isEmpty && !$0.nodeName.isEmpty }
            .map { VTCVrmHumanoidBone(boneName: $0.boneName, nodeName: $0.nodeName) }

        let expressions = selection.expressions.map { expression in
            VrmRendererExpressionDescriptor(
                runtimeName: expression.runtimeName,
                morphTargetBinds: expression.morphTargetBinds.map { bind in
                    VrmRendererMorphTargetBind(
                        nodeIndex: Int(bind.nodeIndex),
                        morphTargetIndex: Int(bind.morphTargetIndex),
                        weight: bind.weight
                    )
                }
            )
        }

        return IOSVrmRuntimeRig(
            specVersion: selection.isVrm0 ? .vrm0 : .vrm1,
            nodeNames: selection.nodeNames,
            humanoidBones: humanoidBones,
            expressions: expressions
        )
    }
}

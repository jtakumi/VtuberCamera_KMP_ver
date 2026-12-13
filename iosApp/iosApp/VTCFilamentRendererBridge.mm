#import "VTCFilamentRendererBridge.h"

#import <QuartzCore/CAMetalLayer.h>

#if __has_include(<filament/Engine.h>)
#define VTC_FILAMENT_HEADERS_AVAILABLE 1
#else
#define VTC_FILAMENT_HEADERS_AVAILABLE 0
#endif

#if VTC_FILAMENT_HEADERS_AVAILABLE
#include <filament/Camera.h>
#include <filament/ColorGrading.h>
#include <filament/Engine.h>
#include <filament/IndirectLight.h>
#include <filament/LightManager.h>
#include <filament/MaterialInstance.h>
#include <filament/RenderableManager.h>
#include <filament/Renderer.h>
#include <filament/Scene.h>
#include <filament/SwapChain.h>
#include <filament/ToneMapper.h>
#include <filament/TransformManager.h>
#include <filament/View.h>
#include <filament/Viewport.h>

#include <backend/PixelBufferDescriptor.h>

#include <gltfio/AssetLoader.h>
#include <gltfio/Animator.h>
#include <gltfio/FilamentAsset.h>
#include <gltfio/FilamentInstance.h>
#include <gltfio/MaterialProvider.h>
#include <gltfio/ResourceLoader.h>
#include <gltfio/TextureProvider.h>
#include <gltfio/materials/uberarchive.h>

#include <utils/Entity.h>
#include <utils/EntityManager.h>
#include <utils/NameComponentManager.h>

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <string>
#include <unordered_map>
#include <utility>
#include <vector>
#endif

typedef NS_ENUM(NSInteger, VTCFilamentRendererErrorCode) {
    VTCFilamentRendererErrorCodeInvalidInput = 0,
    VTCFilamentRendererErrorCodeUnavailable = 1,
    VTCFilamentRendererErrorCodeInvalidAsset = 2,
    VTCFilamentRendererErrorCodeResourceLoadFailed = 3,
};

static NSString *const VTCFilamentRendererErrorDomain = @"io.github.jtakumi.VtuberCamera_KMP_ver.filament";

@interface VTCMetalContainerView : UIView
@end

@implementation VTCMetalContainerView

+ (Class)layerClass {
    return [CAMetalLayer class];
}

@end

/// Neutral avatar scale used before any pinch gesture arrives.
static const float VTCDefaultAvatarScale = 1.0f;

@implementation VTCAvatarRenderState

- (instancetype)init {
    self = [super init];
    if (self != nil) {
        _avatarScale = VTCDefaultAvatarScale;
    }
    return self;
}

@end

@implementation VTCVrmHumanoidBone

- (instancetype)initWithBoneName:(NSString *)boneName nodeName:(NSString *)nodeName {
    self = [super init];
    if (self != nil) {
        _boneName = [boneName copy];
        _nodeName = [nodeName copy];
    }
    return self;
}

@end

@implementation VTCVrmMorphBind

- (instancetype)initWithEntityId:(NSInteger)entityId
                morphTargetIndex:(NSInteger)morphTargetIndex
                          weight:(float)weight {
    self = [super init];
    if (self != nil) {
        _entityId = entityId;
        _morphTargetIndex = morphTargetIndex;
        _weight = weight;
    }
    return self;
}

@end

@implementation VTCVrmExpressionBinding

- (instancetype)initWithChannel:(VTCVrmExpressionChannel)channel
                     morphBinds:(NSArray<VTCVrmMorphBind *> *)morphBinds {
    self = [super init];
    if (self != nil) {
        _channel = channel;
        _morphBinds = [morphBinds copy];
    }
    return self;
}

@end

static VTCAvatarRenderState *VTCCopyAvatarRenderState(VTCAvatarRenderState *state) {
    VTCAvatarRenderState *copy = [[VTCAvatarRenderState alloc] init];
    copy.headYawDegrees = state.headYawDegrees;
    copy.headPitchDegrees = state.headPitchDegrees;
    copy.headRollDegrees = state.headRollDegrees;
    copy.bodySwayDegrees = state.bodySwayDegrees;
    copy.bodyLeanDegrees = state.bodyLeanDegrees;
    copy.leftEyeBlink = state.leftEyeBlink;
    copy.rightEyeBlink = state.rightEyeBlink;
    copy.jawOpen = state.jawOpen;
    copy.mouthSmile = state.mouthSmile;
    copy.avatarScale = state.avatarScale;
    copy.avatarOffsetX = state.avatarOffsetX;
    copy.avatarOffsetY = state.avatarOffsetY;
    copy.trackingConfidence = state.trackingConfidence;
    copy.tracking = state.tracking;
    return copy;
}

#if VTC_FILAMENT_HEADERS_AVAILABLE

namespace {

using namespace filament;
using namespace filament::math;
using utils::Entity;
namespace gltfio = filament::gltfio;

// Framing, lighting and tracking-response constants mirrored from
// AndroidFilamentAvatarRenderer so both platforms frame the avatar identically.
constexpr double kDefaultCameraDistance = 4.0;
constexpr float kMinModelHalfExtent = 0.75f;
constexpr double kModelFitDistanceMultiplier = 2.8;
constexpr double kCameraYawOffsetScale = 0.8;
constexpr double kCameraPitchOffsetScale = 0.45;
constexpr double kMaxYawDegrees = 45.0;
constexpr double kMaxPitchDegrees = 30.0;
constexpr float kLightIntensity = 85000.0f;
constexpr float kIndirectLightIntensity = 95000.0f;
constexpr uint8_t kSceneLayerMask = 0xff;
constexpr uint8_t kSceneLayerVisible = 0x1;
constexpr double kFieldOfViewDegrees = 45.0;
constexpr double kNearPlane = 0.1;
constexpr double kFarPlane = 100.0;

// Matches MIN_AVATAR_SCALE / MAX_AVATAR_SCALE in the shared Compose avatar module.
constexpr float kMinAvatarScale = 0.5f;
constexpr float kMaxAvatarScale = 3.0f;
// Matches MAX_AVATAR_OFFSET in the shared Compose avatar module.
constexpr float kMaxAvatarOffset = 0.5f;

// Relaxed arm pose keeps imported VRM avatars out of their bind/T-pose.
constexpr float kRelaxedLeftArmRollDegrees = -75.0f;
constexpr float kRelaxedRightArmRollDegrees = 75.0f;

constexpr const char* kHeadBoneName = "head";
constexpr const char* kNeckBoneName = "neck";
constexpr const char* kChestBoneName = "chest";
constexpr const char* kSpineBoneName = "spine";
constexpr const char* kLeftUpperArmBoneName = "leftUpperArm";
constexpr const char* kRightUpperArmBoneName = "rightUpperArm";

// GLB container layout, used to normalize the JSON chunk before handing it to gltfio.
constexpr uint32_t kGlbMagic = 0x46546C67;
constexpr uint32_t kGlbVersion = 2;
constexpr uint32_t kGlbJsonChunkType = 0x4E4F534A;
constexpr size_t kGlbHeaderSize = 12;
constexpr size_t kGlbChunkHeaderSize = 8;
constexpr size_t kGlbMinSize = kGlbHeaderSize + kGlbChunkHeaderSize;
constexpr size_t kGlbAlignment = 4;
constexpr uint8_t kGlbJsonPaddingByte = 0x20;

double clampDouble(double value, double lowerBound, double upperBound) {
    return std::min(std::max(value, lowerBound), upperBound);
}

float clampFloat(float value, float lowerBound, float upperBound) {
    return std::min(std::max(value, lowerBound), upperBound);
}

// The shared tracking state is camera-facing. The avatar is displayed as a mirror image, so yaw
// and roll use the opposite direction. ARKit pitch matches VRM 1.0 directly, while the VRM 0.x
// root-basis normalization reverses its vertical direction.
float mirroredTrackingAngle(float degrees) {
    return -degrees;
}

float rendererPitchAngle(float degrees, bool isVrm0) {
    return isVrm0 ? -degrees : degrees;
}

// NaN or out-of-range scales would otherwise collapse or explode the camera distance.
float sanitizeAvatarScale(float scale) {
    if (std::isnan(scale)) {
        return VTCDefaultAvatarScale;
    }
    return clampFloat(scale, kMinAvatarScale, kMaxAvatarScale);
}

// NaN or out-of-range offsets would otherwise push the camera far away from the avatar.
float sanitizeAvatarOffset(float offset) {
    if (std::isnan(offset)) {
        return 0.0f;
    }
    return clampFloat(offset, -kMaxAvatarOffset, kMaxAvatarOffset);
}

double toRadians(double degrees) {
    return degrees * M_PI / 180.0;
}

uint32_t readUint32LE(const uint8_t* bytes, size_t offset) {
    return static_cast<uint32_t>(bytes[offset]) |
           (static_cast<uint32_t>(bytes[offset + 1]) << 8) |
           (static_cast<uint32_t>(bytes[offset + 2]) << 16) |
           (static_cast<uint32_t>(bytes[offset + 3]) << 24);
}

void appendUint32LE(std::vector<uint8_t>& output, uint32_t value) {
    output.push_back(static_cast<uint8_t>(value & 0xFF));
    output.push_back(static_cast<uint8_t>((value >> 8) & 0xFF));
    output.push_back(static_cast<uint8_t>((value >> 16) & 0xFF));
    output.push_back(static_cast<uint8_t>((value >> 24) & 0xFF));
}

// Some VRM exporters escape forward slashes in the GLB JSON chunk, which gltfio's parser
// rejects when resolving buffer/image URIs. Rewrites the chunk in place, mirroring
// AndroidVrmAssetLoader.normalizeJsonEscapedSlashesForGltfio.
std::vector<uint8_t> normalizeJsonEscapedSlashes(const uint8_t* bytes, size_t size) {
    std::vector<uint8_t> original(bytes, bytes + size);
    if (size < kGlbMinSize || readUint32LE(bytes, 0) != kGlbMagic) {
        return original;
    }

    const uint32_t declaredLength = readUint32LE(bytes, 8);
    if (declaredLength > size || declaredLength < kGlbMinSize) {
        return original;
    }

    struct GlbChunk {
        uint32_t type;
        std::vector<uint8_t> payload;
    };

    std::vector<GlbChunk> chunks;
    size_t offset = kGlbHeaderSize;
    bool changed = false;
    while (offset + kGlbChunkHeaderSize <= declaredLength) {
        const uint32_t chunkLength = readUint32LE(bytes, offset);
        const uint32_t chunkType = readUint32LE(bytes, offset + 4);
        if (chunkLength > declaredLength - offset - kGlbChunkHeaderSize) {
            return original;
        }

        const size_t chunkStart = offset + kGlbChunkHeaderSize;
        const size_t chunkEnd = chunkStart + chunkLength;
        std::vector<uint8_t> payload(bytes + chunkStart, bytes + chunkEnd);

        if (chunkType == kGlbJsonChunkType) {
            std::string json(payload.begin(), payload.end());
            // Drop the alignment padding gltfio would otherwise parse as trailing garbage.
            while (!json.empty()) {
                const char last = json.back();
                if (last == ' ' || last == '\0' || last == '\t' || last == '\r' || last == '\n') {
                    json.pop_back();
                } else {
                    break;
                }
            }

            std::string normalized;
            normalized.reserve(json.size());
            for (size_t index = 0; index < json.size(); ++index) {
                if (json[index] == '\\' && index + 1 < json.size() && json[index + 1] == '/') {
                    normalized.push_back('/');
                    ++index;
                } else {
                    normalized.push_back(json[index]);
                }
            }

            if (normalized != json) {
                changed = true;
                payload.assign(normalized.begin(), normalized.end());
                const size_t padding = (kGlbAlignment - (payload.size() % kGlbAlignment)) % kGlbAlignment;
                payload.insert(payload.end(), padding, kGlbJsonPaddingByte);
            }
        }

        chunks.push_back(GlbChunk{chunkType, std::move(payload)});
        offset = chunkEnd;
    }

    if (!changed) {
        return original;
    }

    size_t nextLength = kGlbHeaderSize;
    for (const GlbChunk& chunk : chunks) {
        nextLength += kGlbChunkHeaderSize + chunk.payload.size();
    }

    std::vector<uint8_t> output;
    output.reserve(nextLength);
    appendUint32LE(output, kGlbMagic);
    appendUint32LE(output, kGlbVersion);
    appendUint32LE(output, static_cast<uint32_t>(nextLength));
    for (const GlbChunk& chunk : chunks) {
        appendUint32LE(output, static_cast<uint32_t>(chunk.payload.size()));
        appendUint32LE(output, chunk.type);
        output.insert(output.end(), chunk.payload.begin(), chunk.payload.end());
    }
    return output;
}

// Column-major yaw/pitch/roll composition matching AndroidAvatarRuntimeController.rotationMatrix.
mat4f rotationMatrix(float yawDegrees, float pitchDegrees, float rollDegrees) {
    const float yaw = static_cast<float>(toRadians(yawDegrees));
    const float pitch = static_cast<float>(toRadians(pitchDegrees));
    const float roll = static_cast<float>(toRadians(rollDegrees));

    const float cy = std::cos(yaw);
    const float sy = std::sin(yaw);
    const float cp = std::cos(pitch);
    const float sp = std::sin(pitch);
    const float cr = std::cos(roll);
    const float sr = std::sin(roll);

    const mat4f yawMatrix{
        float4{cy, 0.0f, -sy, 0.0f},
        float4{0.0f, 1.0f, 0.0f, 0.0f},
        float4{sy, 0.0f, cy, 0.0f},
        float4{0.0f, 0.0f, 0.0f, 1.0f},
    };
    const mat4f pitchMatrix{
        float4{1.0f, 0.0f, 0.0f, 0.0f},
        float4{0.0f, cp, sp, 0.0f},
        float4{0.0f, -sp, cp, 0.0f},
        float4{0.0f, 0.0f, 0.0f, 1.0f},
    };
    const mat4f rollMatrix{
        float4{cr, sr, 0.0f, 0.0f},
        float4{-sr, cr, 0.0f, 0.0f},
        float4{0.0f, 0.0f, 1.0f, 0.0f},
        float4{0.0f, 0.0f, 0.0f, 1.0f},
    };

    return yawMatrix * (pitchMatrix * rollMatrix);
}

// VRM 0.x defines visual forward as -Z, while this renderer (and VRM 1.0) uses +Z as
// forward. Applying the conversion to the synthetic asset root keeps humanoid tracking in the
// model's local coordinate system instead of requiring per-bone corrections.
mat4f vrm0ToRendererCoordinates() {
    return mat4f{
        float4{-1.0f, 0.0f, 0.0f, 0.0f},
        float4{0.0f, 1.0f, 0.0f, 0.0f},
        float4{0.0f, 0.0f, -1.0f, 0.0f},
        float4{0.0f, 0.0f, 0.0f, 1.0f},
    };
}

mat4f identityMatrix() {
    return mat4f{
        float4{1.0f, 0.0f, 0.0f, 0.0f},
        float4{0.0f, 1.0f, 0.0f, 0.0f},
        float4{0.0f, 0.0f, 1.0f, 0.0f},
        float4{0.0f, 0.0f, 0.0f, 1.0f},
    };
}

/// Camera target and distance derived from the loaded model's bounding box.
struct SceneFraming {
    double targetX = 0.0;
    double targetY = 0.0;
    double targetZ = 0.0;
    double cameraDistance = kDefaultCameraDistance;
};

struct PoseBinding {
    Entity entity;
    mat4f baseLocalTransform;
    float rotationWeight;
    float swayWeight;
};

struct ArmPoseBinding {
    Entity entity;
    mat4f baseLocalTransform;
    float rollDegrees;
};

struct MorphBind {
    Entity entity;
    size_t morphTargetIndex;
    float weight;
};

struct ExpressionBinding {
    VTCVrmExpressionChannel channel;
    std::vector<MorphBind> morphBinds;
};

struct AvatarReadbackRequest {
    void (^completion)(UIImage * _Nullable);
    uint32_t width;
    uint32_t height;
};

static UIImage * _Nullable VTCImageFromAvatarPixels(NSData *pixels, uint32_t width, uint32_t height) {
    CGDataProviderRef provider = CGDataProviderCreateWithCFData((__bridge CFDataRef)pixels);
    if (provider == nullptr) return nil;
    CGColorSpaceRef colorSpace = CGColorSpaceCreateDeviceRGB();
    const auto bitmapInfo = static_cast<CGBitmapInfo>(
        static_cast<uint32_t>(kCGBitmapByteOrder32Big) |
        static_cast<uint32_t>(kCGImageAlphaPremultipliedLast));
    CGImageRef image = CGImageCreate(width, height, 8, 32, width * 4, colorSpace, bitmapInfo,
                                    provider, nullptr, true, kCGRenderingIntentDefault);
    UIImage *result = image == nullptr ? nil : [UIImage imageWithCGImage:image];
    if (image != nullptr) CGImageRelease(image);
    CGColorSpaceRelease(colorSpace);
    CGDataProviderRelease(provider);
    return result;
}

/// Owns the Filament engine and everything drawn into the avatar overlay.
class AvatarScene {
public:
    /// Returns nullptr when the Metal backend or engine cannot be created, letting the
    /// caller fall back to the static avatar preview.
    static AvatarScene* create(CAMetalLayer* layer) {
        Engine* engine = Engine::Builder().backend(backend::Backend::METAL).build();
        if (engine == nullptr) {
            return nullptr;
        }
        return new AvatarScene(engine, layer);
    }

    ~AvatarScene() {
        clearAvatar();

        // Let the backend finish with the asset's buffers before the loaders that own the
        // matching CPU-side blobs go away.
        mEngine->flushAndWait();

        mResourceLoader->evictResourceData();
        delete mResourceLoader;
        delete mStbTextureProvider;
        delete mKtxTextureProvider;
        gltfio::AssetLoader::destroy(&mAssetLoader);
        delete mMaterialProvider;
        delete mNameComponentManager;

        mScene->remove(mLightEntity);
        mEngine->destroy(mLightEntity);
        utils::EntityManager::get().destroy(mLightEntity);

        mScene->setIndirectLight(nullptr);
        mEngine->destroy(mIndirectLight);

        destroySwapChain();
        mEngine->destroy(mRenderer);
        mEngine->destroy(mView);
        mEngine->destroy(mColorGrading);
        mEngine->destroy(mScene);
        mEngine->destroyCameraComponent(mCameraEntity);
        utils::EntityManager::get().destroy(mCameraEntity);
        Engine::destroy(&mEngine);
    }

    bool loadAvatar(const uint8_t* bytes,
                    size_t size,
                    const std::vector<std::pair<std::string, std::string>>& humanoidBones,
                    bool isVrm0,
                    VTCFilamentRendererErrorCode& errorCode) {
        clearAvatar();

        const std::vector<uint8_t> renderBytes = normalizeJsonEscapedSlashes(bytes, size);
        gltfio::FilamentAsset* asset = mAssetLoader->createAsset(renderBytes.data(),
                                                                static_cast<uint32_t>(renderBytes.size()));
        if (asset == nullptr) {
            errorCode = VTCFilamentRendererErrorCodeInvalidAsset;
            return false;
        }

        if (!mResourceLoader->loadResources(asset)) {
            mAssetLoader->destroyAsset(asset);
            errorCode = VTCFilamentRendererErrorCodeResourceLoadFailed;
            return false;
        }
        mResourceLoader->evictResourceData();
        asset->releaseSourceData();

        mAsset = asset;
        mIsVrm0 = isVrm0;
        configureRenderables();
        normalizeVrmForwardDirection(isVrm0);
        createPoseBindings(humanoidBones, isVrm0);
        createMorphTargetBuffers();
        mFraming = framingForAsset(asset, isVrm0);
        mScene->addEntities(asset->getEntities(), asset->getEntityCount());
        applyAvatarState();
        return true;
    }

    void clearAvatar() {
        if (mAsset == nullptr) {
            return;
        }
        mScene->removeEntities(mAsset->getEntities(), mAsset->getEntityCount());
        mAssetLoader->destroyAsset(mAsset);
        mAsset = nullptr;
        mPoseBindings.clear();
        mArmPoseBindings.clear();
        mExpressionBindings.clear();
        mMorphWeights.clear();
        mFraming = SceneFraming{};
    }

    bool hasAvatar() const { return mAsset != nullptr; }

    Entity entityForNodeName(const std::string& nodeName) const {
        if (mAsset == nullptr || nodeName.empty()) {
            return Entity{};
        }
        return mAsset->getFirstEntityByName(nodeName.c_str());
    }

    void setExpressionBindings(std::vector<ExpressionBinding> bindings) {
        mExpressionBindings = std::move(bindings);
        applyExpressions();
    }

    void setAvatarState(VTCAvatarRenderState* state) {
        mHeadYawDegrees = state.headYawDegrees;
        mHeadPitchDegrees = state.headPitchDegrees;
        mHeadRollDegrees = state.headRollDegrees;
        mBodySwayDegrees = state.bodySwayDegrees;
        mBodyLeanDegrees = state.bodyLeanDegrees;
        mLeftEyeBlink = state.leftEyeBlink;
        mRightEyeBlink = state.rightEyeBlink;
        mJawOpen = state.jawOpen;
        mMouthSmile = state.mouthSmile;
        mAvatarScale = sanitizeAvatarScale(state.avatarScale);
        mAvatarOffsetX = sanitizeAvatarOffset(state.avatarOffsetX);
        mAvatarOffsetY = sanitizeAvatarOffset(state.avatarOffsetY);
        mTrackingConfidence = state.trackingConfidence;
        mIsTracking = state.tracking;
        applyAvatarState();
    }

    void resize(uint32_t widthPixels, uint32_t heightPixels) {
        const uint32_t width = std::max<uint32_t>(widthPixels, 1);
        const uint32_t height = std::max<uint32_t>(heightPixels, 1);
        if (width == mWidth && height == mHeight) {
            return;
        }
        mWidth = width;
        mHeight = height;

        mView->setViewport({0, 0, width, height});
        mCamera->setProjection(kFieldOfViewDegrees,
                               static_cast<double>(width) / static_cast<double>(height),
                               kNearPlane,
                               kFarPlane,
                               Camera::Fov::VERTICAL);
        updateCamera();
    }

    // Returns false when the frame was unavailable, so a pending photo readback can be retried.
    bool draw(void (^ _Nullable capture)(UIImage * _Nullable)) {
        if (mWidth == 0 || mHeight == 0) {
            return false;
        }
        if (!ensureSwapChain()) {
            return false;
        }
        if (mRenderer->beginFrame(mSwapChain)) {
            mRenderer->render(mView);
            if (capture != nil) {
                const size_t byteCount = static_cast<size_t>(mWidth) * mHeight * 4;
                void *pixels = malloc(byteCount);
                if (pixels == nullptr) {
                    capture(nil);
                } else {
                    auto *request = new AvatarReadbackRequest{[capture copy], mWidth, mHeight};
                    mRenderer->readPixels(0, 0, mWidth, mHeight,
                        backend::PixelBufferDescriptor(
                            pixels, byteCount, backend::PixelDataFormat::RGBA,
                            backend::PixelDataType::UBYTE, 1,
                            0, 0, 0,
                            [](void *buffer, size_t size, void *user) {
                                auto *request = static_cast<AvatarReadbackRequest *>(user);
                                NSData *data = [NSData dataWithBytes:buffer length:size];
                                auto completion = request->completion;
                                const uint32_t width = request->width;
                                const uint32_t height = request->height;
                                free(buffer);
                                delete request;
                                dispatch_async(dispatch_get_main_queue(), ^{
                                    completion(VTCImageFromAvatarPixels(data, width, height));
                                });
                            }, request));
                }
            }
            mRenderer->endFrame();
            return true;
        }
        return false;
    }

    void setClearColor(float red, float green, float blue, float alpha) {
        Renderer::ClearOptions clearOptions = mRenderer->getClearOptions();
        clearOptions.clear = true;
        clearOptions.clearColor = {
            std::clamp(red, 0.0f, 1.0f),
            std::clamp(green, 0.0f, 1.0f),
            std::clamp(blue, 0.0f, 1.0f),
            std::clamp(alpha, 0.0f, 1.0f),
        };
        mRenderer->setClearOptions(clearOptions);
    }

private:
    AvatarScene(Engine* engine, CAMetalLayer* layer) : mEngine(engine), mLayer(layer) {
        mRenderer = mEngine->createRenderer();
        mScene = mEngine->createScene();
        mView = mEngine->createView();
        mCameraEntity = utils::EntityManager::get().create();
        mCamera = mEngine->createCamera(mCameraEntity);
        mLightEntity = utils::EntityManager::get().create();

        Renderer::ClearOptions clearOptions = mRenderer->getClearOptions();
        clearOptions.clear = true;
        clearOptions.clearColor = {0.0f, 0.0f, 0.0f, 0.0f};
        mRenderer->setClearOptions(clearOptions);

        mView->setScene(mScene);
        mView->setCamera(mCamera);
        mView->setBlendMode(View::BlendMode::TRANSLUCENT);

        // 既定の ACES は明るい色を白寄りに潰すため、VRoid で設定した服や肌の色が残るよう Linear にする。
        LinearToneMapper linearToneMapper;
        mColorGrading = ColorGrading::Builder().toneMapper(&linearToneMapper).build(*mEngine);
        mView->setColorGrading(mColorGrading);

        const float3 irradiance[1] = {float3{1.0f, 1.0f, 1.0f}};
        mIndirectLight = IndirectLight::Builder()
                             .irradiance(1, irradiance)
                             .intensity(kIndirectLightIntensity)
                             .build(*mEngine);
        mScene->setIndirectLight(mIndirectLight);

        LightManager::Builder(LightManager::Type::DIRECTIONAL)
            .direction({0.35f, -1.0f, -0.45f})
            .color({1.0f, 0.98f, 0.95f})
            .intensity(kLightIntensity)
            .build(*mEngine, mLightEntity);
        mScene->addEntity(mLightEntity);

        // gltfio only retains glTF node names when it is given a NameComponentManager, and
        // resolving VRM humanoid bones depends on looking those names up after loading.
        mNameComponentManager = new utils::NameComponentManager(utils::EntityManager::get());
        mMaterialProvider = gltfio::createUbershaderProvider(mEngine,
                                                            UBERARCHIVE_DEFAULT_DATA,
                                                            UBERARCHIVE_DEFAULT_SIZE);

        gltfio::AssetConfiguration assetConfiguration{};
        assetConfiguration.engine = mEngine;
        assetConfiguration.materials = mMaterialProvider;
        assetConfiguration.names = mNameComponentManager;
        assetConfiguration.entities = &utils::EntityManager::get();
        mAssetLoader = gltfio::AssetLoader::create(assetConfiguration);

        gltfio::ResourceConfiguration resourceConfiguration{};
        resourceConfiguration.engine = mEngine;
        resourceConfiguration.gltfPath = nullptr;
        resourceConfiguration.normalizeSkinningWeights = true;
        mResourceLoader = new gltfio::ResourceLoader(resourceConfiguration);
        mStbTextureProvider = gltfio::createStbProvider(mEngine);
        mKtxTextureProvider = gltfio::createKtx2Provider(mEngine);
        mResourceLoader->addTextureProvider("image/png", mStbTextureProvider);
        mResourceLoader->addTextureProvider("image/jpeg", mStbTextureProvider);
        mResourceLoader->addTextureProvider("image/ktx2", mKtxTextureProvider);

        updateCamera();
    }

    bool ensureSwapChain() {
        if (mSwapChain != nullptr) {
            return true;
        }
        mSwapChain = mEngine->createSwapChain((__bridge void*)mLayer, SwapChain::CONFIG_TRANSPARENT);
        return mSwapChain != nullptr;
    }

    void destroySwapChain() {
        if (mSwapChain != nullptr) {
            mEngine->destroy(mSwapChain);
            mSwapChain = nullptr;
        }
    }

    // Mirrors AndroidAvatarRenderBridge.configureRenderables so VRM meshes stay visible from
    // both sides and are never culled out of the overlay.
    void configureRenderables() {
        RenderableManager& renderableManager = mEngine->getRenderableManager();
        const Entity* entities = mAsset->getRenderableEntities();
        const size_t count = mAsset->getRenderableEntityCount();
        for (size_t index = 0; index < count; ++index) {
            auto instance = renderableManager.getInstance(entities[index]);
            if (!instance) {
                continue;
            }
            renderableManager.setLayerMask(instance, kSceneLayerMask, kSceneLayerVisible);
            renderableManager.setCulling(instance, false);
            const size_t primitiveCount = renderableManager.getPrimitiveCount(instance);
            for (size_t primitive = 0; primitive < primitiveCount; ++primitive) {
                MaterialInstance* material = renderableManager.getMaterialInstanceAt(instance, primitive);
                if (material != nullptr) {
                    material->setDoubleSided(true);
                }
            }
        }
    }

    static SceneFraming framingForAsset(gltfio::FilamentAsset* asset, bool isVrm0) {
        const Aabb bounds = asset->getBoundingBox();
        const float3 center = bounds.center();
        const float3 halfExtent = bounds.extent();
        const float maxHalfExtent = std::max(std::max(halfExtent.x, halfExtent.y),
                                             std::max(halfExtent.z, kMinModelHalfExtent));
        SceneFraming framing;
        const double horizontalCoordinateSign = isVrm0 ? -1.0 : 1.0;
        framing.targetX = static_cast<double>(center.x) * horizontalCoordinateSign;
        framing.targetY = static_cast<double>(center.y);
        framing.targetZ = static_cast<double>(center.z) * horizontalCoordinateSign;
        framing.cameraDistance = std::max(kDefaultCameraDistance,
                                          static_cast<double>(maxHalfExtent) * kModelFitDistanceMultiplier);
        return framing;
    }

    void normalizeVrmForwardDirection(bool isVrm0) {
        const auto rootInstance = mEngine->getTransformManager().getInstance(mAsset->getRoot());
        if (!rootInstance) {
            return;
        }
        mEngine->getTransformManager().setTransform(
            rootInstance,
            isVrm0 ? vrm0ToRendererCoordinates() : identityMatrix());
    }

    // Mirrors AndroidAvatarRuntimeController.createPoseBindings: head carries the rotation weight
    // of any joint the model is missing, so tracking still moves an incompletely rigged avatar.
    void createPoseBindings(const std::vector<std::pair<std::string, std::string>>& humanoidBones,
                            bool isVrm0) {
        struct BoneWeight {
            const char* name;
            float rotationWeight;
            float swayWeight;
        };
        const BoneWeight specs[] = {
            {kHeadBoneName, 0.82f, 0.0f},
            {kNeckBoneName, 0.18f, 0.32f},
            {kChestBoneName, 0.0f, 0.72f},
            {kSpineBoneName, 0.0f, 0.55f},
        };

        TransformManager& transformManager = mEngine->getTransformManager();
        std::unordered_map<std::string, Entity> boneEntities;
        for (const auto& bone : humanoidBones) {
            const Entity entity = entityForNodeName(bone.second);
            if (!entity.isNull()) {
                boneEntities.emplace(bone.first, entity);
            }
        }

        if (boneEntities.find(kHeadBoneName) == boneEntities.end()) {
            return;
        }

        float missingRotationWeight = 0.0f;
        for (const BoneWeight& spec : specs) {
            if (boneEntities.find(spec.name) == boneEntities.end()) {
                missingRotationWeight += spec.rotationWeight;
            }
        }

        for (const BoneWeight& spec : specs) {
            const auto found = boneEntities.find(spec.name);
            if (found == boneEntities.end()) {
                continue;
            }
            const auto transformInstance = transformManager.getInstance(found->second);
            if (!transformInstance) {
                continue;
            }
            const float extraWeight = std::strcmp(spec.name, kHeadBoneName) == 0 ? missingRotationWeight : 0.0f;
            mPoseBindings.push_back(PoseBinding{
                found->second,
                transformManager.getTransform(transformInstance),
                spec.rotationWeight + extraWeight,
                spec.swayWeight,
            });
        }

        const std::pair<const char*, float> armSpecs[] = {
            {kLeftUpperArmBoneName, kRelaxedLeftArmRollDegrees * (isVrm0 ? -1.0f : 1.0f)},
            {kRightUpperArmBoneName, kRelaxedRightArmRollDegrees * (isVrm0 ? -1.0f : 1.0f)},
        };
        for (const auto& spec : armSpecs) {
            const auto found = boneEntities.find(spec.first);
            if (found == boneEntities.end()) {
                continue;
            }
            const auto transformInstance = transformManager.getInstance(found->second);
            if (!transformInstance) {
                continue;
            }
            mArmPoseBindings.push_back(ArmPoseBinding{
                found->second,
                transformManager.getTransform(transformInstance),
                spec.second,
            });
        }
    }

    void createMorphTargetBuffers() {
        RenderableManager& renderableManager = mEngine->getRenderableManager();
        const Entity* entities = mAsset->getRenderableEntities();
        const size_t count = mAsset->getRenderableEntityCount();
        for (size_t index = 0; index < count; ++index) {
            const auto instance = renderableManager.getInstance(entities[index]);
            if (!instance) {
                continue;
            }
            const size_t morphTargetCount = renderableManager.getMorphTargetCount(instance);
            if (morphTargetCount > 0) {
                mMorphWeights.emplace(entities[index], std::vector<float>(morphTargetCount, 0.0f));
            }
        }
    }

    void applyAvatarState() {
        applyRelaxedArmPose();
        applyHeadPose();
        applyExpressions();
        updateBoneMatrices();
        updateCamera();
    }

    // Changing a joint's TransformManager matrix does not automatically update the matrices
    // consumed by skinned renderables. Keep this in the same state-application path as Android's
    // Animator.updateBoneMatrices call so the relaxed arm pose is visible from the first frame.
    void updateBoneMatrices() {
        if (mAsset == nullptr) {
            return;
        }
        gltfio::FilamentInstance* instance = mAsset->getInstance();
        if (instance == nullptr) {
            return;
        }
        gltfio::Animator* animator = instance->getAnimator();
        if (animator != nullptr) {
            animator->updateBoneMatrices();
        }
    }

    void applyHeadPose() {
        if (mPoseBindings.empty()) {
            return;
        }
        TransformManager& transformManager = mEngine->getTransformManager();
        for (const PoseBinding& binding : mPoseBindings) {
            const auto instance = transformManager.getInstance(binding.entity);
            if (!instance) {
                continue;
            }
            const mat4f rotation = rotationMatrix(
                mirroredTrackingAngle(mHeadYawDegrees) * binding.rotationWeight +
                    mirroredTrackingAngle(mBodySwayDegrees) * binding.swayWeight,
                rendererPitchAngle(mHeadPitchDegrees, mIsVrm0) * binding.rotationWeight +
                    rendererPitchAngle(mBodyLeanDegrees, mIsVrm0) * binding.swayWeight,
                mirroredTrackingAngle(mHeadRollDegrees) * binding.rotationWeight -
                    mirroredTrackingAngle(mBodySwayDegrees) * binding.swayWeight * 0.35f);
            transformManager.setTransform(instance, binding.baseLocalTransform * rotation);
        }
    }

    void applyRelaxedArmPose() {
        if (mArmPoseBindings.empty()) {
            return;
        }
        TransformManager& transformManager = mEngine->getTransformManager();
        for (const ArmPoseBinding& binding : mArmPoseBindings) {
            const auto instance = transformManager.getInstance(binding.entity);
            if (!instance) {
                continue;
            }
            const mat4f rotation = rotationMatrix(0.0f, 0.0f, binding.rollDegrees);
            transformManager.setTransform(instance, binding.baseLocalTransform * rotation);
        }
    }

    void applyExpressions() {
        if (mMorphWeights.empty()) {
            return;
        }

        for (auto& entry : mMorphWeights) {
            std::fill(entry.second.begin(), entry.second.end(), 0.0f);
        }

        for (const ExpressionBinding& binding : mExpressionBindings) {
            const float expressionWeight = clampFloat(weightForChannel(binding.channel), 0.0f, 1.0f);
            if (expressionWeight <= 0.0f) {
                continue;
            }
            for (const MorphBind& morphBind : binding.morphBinds) {
                const auto found = mMorphWeights.find(morphBind.entity);
                if (found == mMorphWeights.end()) {
                    continue;
                }
                std::vector<float>& weights = found->second;
                if (morphBind.morphTargetIndex >= weights.size()) {
                    continue;
                }
                weights[morphBind.morphTargetIndex] = clampFloat(
                    weights[morphBind.morphTargetIndex] + expressionWeight * morphBind.weight, 0.0f, 1.0f);
            }
        }

        RenderableManager& renderableManager = mEngine->getRenderableManager();
        for (const auto& entry : mMorphWeights) {
            const auto instance = renderableManager.getInstance(entry.first);
            if (!instance) {
                continue;
            }
            renderableManager.setMorphWeights(instance, entry.second.data(), entry.second.size(), 0);
        }
    }

    float weightForChannel(VTCVrmExpressionChannel channel) const {
        switch (channel) {
            case VTCVrmExpressionChannelBlinkLeft:
                return mLeftEyeBlink;
            case VTCVrmExpressionChannelBlinkRight:
                return mRightEyeBlink;
            case VTCVrmExpressionChannelJawOpen:
                return mJawOpen;
            case VTCVrmExpressionChannelSmile:
                return mMouthSmile;
        }
        return 0.0f;
    }

    // Mirrors AndroidFilamentAvatarRenderer.updateCameraLookAt: a larger avatar scale pulls the
    // camera closer so the model appears to grow inside the 3D scene. The drag offset pans the
    // camera and its look-at point together, opposite to the avatar's on-screen movement, by a
    // fraction of the visible width/height at the avatar's distance so it tracks the finger.
    void updateCamera() {
        const double scaledCameraDistance = mFraming.cameraDistance / static_cast<double>(mAvatarScale);
        const double visibleHeight = 2.0 * scaledCameraDistance * std::tan(toRadians(kFieldOfViewDegrees) / 2.0);
        const double aspect = (mWidth > 0 && mHeight > 0)
            ? static_cast<double>(mWidth) / static_cast<double>(mHeight)
            : 1.0;
        const double visibleWidth = visibleHeight * aspect;
        const double panX = -static_cast<double>(mAvatarOffsetX) * visibleWidth;
        const double panY = static_cast<double>(mAvatarOffsetY) * visibleHeight;
        const double trackingInfluence =
            mIsTracking ? clampDouble(static_cast<double>(mTrackingConfidence), 0.0, 1.0) : 0.0;
        // The camera distance/height must not depend on expressions (mouth open etc.), otherwise
        // the avatar appears to change size every time the mouth moves.
        const double yawRadians = toRadians(clampDouble(
            static_cast<double>(mirroredTrackingAngle(mHeadYawDegrees)),
            -kMaxYawDegrees,
            kMaxYawDegrees));
        const double pitchRadians = toRadians(clampDouble(
            static_cast<double>(rendererPitchAngle(mHeadPitchDegrees, mIsVrm0)),
            -kMaxPitchDegrees,
            kMaxPitchDegrees));

        mCamera->lookAt(
            double3{
                mFraming.targetX + panX + std::sin(yawRadians) * kCameraYawOffsetScale * trackingInfluence,
                mFraming.targetY + panY + std::sin(pitchRadians) * kCameraPitchOffsetScale * trackingInfluence,
                mFraming.targetZ + scaledCameraDistance,
            },
            double3{mFraming.targetX + panX, mFraming.targetY + panY, mFraming.targetZ},
            double3{0.0, 1.0, 0.0});
    }

    Engine* mEngine = nullptr;
    CAMetalLayer* mLayer = nil;
    Renderer* mRenderer = nullptr;
    Scene* mScene = nullptr;
    View* mView = nullptr;
    Camera* mCamera = nullptr;
    SwapChain* mSwapChain = nullptr;
    IndirectLight* mIndirectLight = nullptr;
    ColorGrading* mColorGrading = nullptr;
    Entity mCameraEntity;
    Entity mLightEntity;

    utils::NameComponentManager* mNameComponentManager = nullptr;
    gltfio::MaterialProvider* mMaterialProvider = nullptr;
    gltfio::AssetLoader* mAssetLoader = nullptr;
    gltfio::ResourceLoader* mResourceLoader = nullptr;
    gltfio::TextureProvider* mStbTextureProvider = nullptr;
    gltfio::TextureProvider* mKtxTextureProvider = nullptr;

    gltfio::FilamentAsset* mAsset = nullptr;
    std::vector<PoseBinding> mPoseBindings;
    std::vector<ArmPoseBinding> mArmPoseBindings;
    std::vector<ExpressionBinding> mExpressionBindings;
    std::unordered_map<Entity, std::vector<float>, Entity::Hasher> mMorphWeights;
    SceneFraming mFraming;

    uint32_t mWidth = 0;
    uint32_t mHeight = 0;

    float mHeadYawDegrees = 0.0f;
    float mHeadPitchDegrees = 0.0f;
    float mHeadRollDegrees = 0.0f;
    float mBodySwayDegrees = 0.0f;
    float mBodyLeanDegrees = 0.0f;
    float mLeftEyeBlink = 0.0f;
    float mRightEyeBlink = 0.0f;
    float mJawOpen = 0.0f;
    float mMouthSmile = 0.0f;
    float mAvatarScale = VTCDefaultAvatarScale;
    float mAvatarOffsetX = 0.0f;
    float mAvatarOffsetY = 0.0f;
    float mTrackingConfidence = 0.0f;
    bool mIsTracking = false;
    bool mIsVrm0 = false;
};

}  // namespace

#endif  // VTC_FILAMENT_HEADERS_AVAILABLE

@interface VTCFilamentRendererBridge ()

@property (nonatomic, strong) UIView *renderView;
@property (nonatomic, strong) VTCAvatarRenderState *latestAvatarState;

@end

@implementation VTCFilamentRendererBridge {
#if VTC_FILAMENT_HEADERS_AVAILABLE
    AvatarScene *_scene;
    void (^_pendingAvatarCapture)(UIImage * _Nullable);
#endif
}

- (instancetype)init {
    self = [super init];
    if (self != nil) {
        _renderView = [[VTCMetalContainerView alloc] initWithFrame:CGRectZero];
        _renderView.backgroundColor = [UIColor clearColor];
        _renderView.opaque = NO;
        _latestAvatarState = [[VTCAvatarRenderState alloc] init];
#if VTC_FILAMENT_HEADERS_AVAILABLE
        CAMetalLayer *layer = (CAMetalLayer *)_renderView.layer;
        layer.opaque = NO;
        _scene = AvatarScene::create(layer);
#endif
    }
    return self;
}

- (void)dealloc {
#if VTC_FILAMENT_HEADERS_AVAILABLE
    if (_pendingAvatarCapture != nil) {
        _pendingAvatarCapture(nil);
        _pendingAvatarCapture = nil;
    }
    delete _scene;
    _scene = nullptr;
#endif
}

- (BOOL)isRenderingAvailable {
#if VTC_FILAMENT_HEADERS_AVAILABLE
    return _scene != nullptr;
#else
    return NO;
#endif
}

- (BOOL)isAvatarLoaded {
#if VTC_FILAMENT_HEADERS_AVAILABLE
    return _scene != nullptr && _scene->hasAvatar();
#else
    return NO;
#endif
}

- (void)setClearColorWithRed:(float)red
                       green:(float)green
                        blue:(float)blue
                       alpha:(float)alpha {
#if VTC_FILAMENT_HEADERS_AVAILABLE
    if (_scene != nullptr) {
        _scene->setClearColor(red, green, blue, alpha);
    }
#endif
}

- (void)captureAvatarImageWithCompletion:(void (^)(UIImage * _Nullable))completion {
#if VTC_FILAMENT_HEADERS_AVAILABLE
    if (_scene != nullptr && _scene->hasAvatar()) {
        if (_pendingAvatarCapture != nil) {
            _pendingAvatarCapture(nil);
        }
        _pendingAvatarCapture = [completion copy];
        [self drawIfNeeded];
        return;
    }
#endif
    completion(nil);
}

- (BOOL)loadAvatarWithData:(NSData *)data
             humanoidBones:(NSArray<VTCVrmHumanoidBone *> *)humanoidBones
                     error:(NSError * _Nullable __autoreleasing *)error {
    return [self loadAvatarWithData:data
                       humanoidBones:humanoidBones
                              isVrm0:NO
                                error:error];
}

- (BOOL)loadAvatarWithData:(NSData *)data
             humanoidBones:(NSArray<VTCVrmHumanoidBone *> *)humanoidBones
                    isVrm0:(BOOL)isVrm0
                      error:(NSError * _Nullable __autoreleasing *)error {
    if (data.length == 0) {
        [self populateError:error
                       code:VTCFilamentRendererErrorCodeInvalidInput
                    message:@"Avatar data must not be empty."];
        return NO;
    }

#if VTC_FILAMENT_HEADERS_AVAILABLE
    if (_scene == nullptr) {
        [self populateError:error
                       code:VTCFilamentRendererErrorCodeUnavailable
                    message:@"The Filament engine could not be created on this device."];
        return NO;
    }

    std::vector<std::pair<std::string, std::string>> bones;
    bones.reserve(humanoidBones.count);
    for (VTCVrmHumanoidBone *bone in humanoidBones) {
        if (bone.boneName.length == 0 || bone.nodeName.length == 0) {
            continue;
        }
        bones.emplace_back(bone.boneName.UTF8String, bone.nodeName.UTF8String);
    }

    VTCFilamentRendererErrorCode errorCode = VTCFilamentRendererErrorCodeInvalidAsset;
    const BOOL didLoad = _scene->loadAvatar(static_cast<const uint8_t *>(data.bytes),
                                            data.length,
                                            bones,
                                            isVrm0,
                                            errorCode);
    if (!didLoad) {
        NSString *message = errorCode == VTCFilamentRendererErrorCodeResourceLoadFailed
            ? @"The avatar's buffers or textures could not be uploaded to the GPU."
            : @"The selected file is not a readable glTF/VRM asset.";
        [self populateError:error code:errorCode message:message];
        return NO;
    }

    _scene->setAvatarState(self.latestAvatarState);
    return YES;
#else
    [self populateError:error
                   code:VTCFilamentRendererErrorCodeUnavailable
                message:@"The Filament SDK is not vendored into iosApp; run scripts/setup_filament_ios.sh."];
    return NO;
#endif
}

- (NSArray<NSNumber *> *)entityIdsForNodeNames:(NSArray<NSString *> *)nodeNames {
    NSMutableArray<NSNumber *> *entityIds = [NSMutableArray arrayWithCapacity:nodeNames.count];
#if VTC_FILAMENT_HEADERS_AVAILABLE
    for (NSString *nodeName in nodeNames) {
        utils::Entity entity;
        if (_scene != nullptr && nodeName.length > 0) {
            entity = _scene->entityForNodeName(nodeName.UTF8String);
        }
        [entityIds addObject:@(entity.isNull() ? NSNotFound : (NSInteger)entity.getId())];
    }
#else
    for (NSString *nodeName in nodeNames) {
        (void)nodeName;
        [entityIds addObject:@(NSNotFound)];
    }
#endif
    return entityIds;
}

- (void)setExpressionBindings:(NSArray<VTCVrmExpressionBinding *> *)expressionBindings {
#if VTC_FILAMENT_HEADERS_AVAILABLE
    if (_scene == nullptr) {
        return;
    }
    std::vector<ExpressionBinding> bindings;
    bindings.reserve(expressionBindings.count);
    for (VTCVrmExpressionBinding *binding in expressionBindings) {
        std::vector<MorphBind> morphBinds;
        morphBinds.reserve(binding.morphBinds.count);
        for (VTCVrmMorphBind *morphBind in binding.morphBinds) {
            if (morphBind.entityId == NSNotFound || morphBind.morphTargetIndex < 0) {
                continue;
            }
            morphBinds.push_back(MorphBind{
                utils::Entity::import(static_cast<int32_t>(morphBind.entityId)),
                static_cast<size_t>(morphBind.morphTargetIndex),
                morphBind.weight,
            });
        }
        if (!morphBinds.empty()) {
            bindings.push_back(ExpressionBinding{binding.channel, std::move(morphBinds)});
        }
    }
    _scene->setExpressionBindings(std::move(bindings));
#else
    (void)expressionBindings;
#endif
}

- (void)clearAvatar {
#if VTC_FILAMENT_HEADERS_AVAILABLE
    if (_scene != nullptr) {
        _scene->clearAvatar();
    }
#endif
}

- (void)updateAvatarState:(VTCAvatarRenderState *)state {
    self.latestAvatarState = VTCCopyAvatarRenderState(state);
#if VTC_FILAMENT_HEADERS_AVAILABLE
    if (_scene != nullptr) {
        _scene->setAvatarState(self.latestAvatarState);
    }
#endif
}

- (void)resizeToBounds:(CGRect)bounds contentScale:(CGFloat)contentScale {
    self.renderView.frame = bounds;

    CGFloat fallbackScale = self.renderView.window.screen.scale;
    if (fallbackScale <= 0) {
        fallbackScale = 1.0;
    }
    const CGFloat scale = contentScale > 0 ? contentScale : fallbackScale;
    self.renderView.contentScaleFactor = scale;

    const CGFloat widthPixels = bounds.size.width * scale;
    const CGFloat heightPixels = bounds.size.height * scale;
    if (widthPixels <= 0 || heightPixels <= 0) {
        return;
    }

#if VTC_FILAMENT_HEADERS_AVAILABLE
    CAMetalLayer *layer = (CAMetalLayer *)self.renderView.layer;
    layer.drawableSize = CGSizeMake(widthPixels, heightPixels);
    if (_scene != nullptr) {
        _scene->resize(static_cast<uint32_t>(widthPixels), static_cast<uint32_t>(heightPixels));
    }
#endif
}

- (void)drawIfNeeded {
#if VTC_FILAMENT_HEADERS_AVAILABLE
    if (_scene != nullptr) {
        if (_scene->draw(_pendingAvatarCapture)) {
            _pendingAvatarCapture = nil;
        }
    }
#endif
}

- (void)populateError:(NSError * _Nullable __autoreleasing *)error
                 code:(VTCFilamentRendererErrorCode)code
              message:(NSString *)message {
    if (error == nil) {
        return;
    }
    *error = [NSError errorWithDomain:VTCFilamentRendererErrorDomain
                                 code:code
                             userInfo:@{NSLocalizedDescriptionKey: message}];
}

@end

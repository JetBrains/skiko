#ifdef SK_METAL

#import <jawt.h>
#import <jawt_md.h>

#import <Cocoa/Cocoa.h>
#import <QuartzCore/QuartzCore.h>
#import <Metal/Metal.h>
#import <QuartzCore/CAMetalLayer.h>

#include "common/interop.hh"

#import "MetalDevice.h"

#include <assert.h>

// Defined later in this file; forward-declared so AWTMetalLayer (below) can use it.
static void javaDrawFrameWhileLiveResizing(jobject renderer, jint width, jint height, jboolean isResizeFrame);

@interface AWTMetalLayer ()
- (void)drawFrameWhileLiveResizing:(CGSize)pixelSize isResizeFrame:(jboolean)isResizeFrame;
@end

@implementation AWTMetalLayer

- (id)init
{
    self = [super init];

    assert(self != NULL);

    [self removeAllAnimations];
    [self setAutoresizingMask: (kCALayerWidthSizable|kCALayerHeightSizable)];
    [self setNeedsDisplayOnBoundsChange: YES];

    return self;
}

- (CGSize)pixelSize
{
    CGFloat scale = self.contentsScale;
    int pixelWidth = (int)(self.bounds.size.width * scale);
    int pixelHeight = (int)(self.bounds.size.height * scale);
    return CGSizeMake(pixelWidth, pixelHeight);
}

/// During a live resize this fires (on the AppKit main thread) when the layer autoresizes to track the
/// window. We update drawableSize and synchronously draw + present, all within the ambient
/// CATransaction that is also committing the window's new size, so content and backing stay in sync.
- (void)setBounds:(CGRect)bounds
{
    [super setBounds:bounds];
    if (!self.liveResizing || self.javaRef == NULL) {
        return;
    }

    CGSize pixelSize = self.pixelSize;
    if (pixelSize.width <= 0 || pixelSize.height <= 0) {
        return;
    }

    jboolean isResizeFrame = !CGSizeEqualToSize(self.drawableSize, pixelSize);
    self.drawableSize = pixelSize;

    [self drawFrameWhileLiveResizing:pixelSize isResizeFrame:isResizeFrame];
}

- (void)drawFrameWhileLiveResizing:(CGSize)pixelSize isResizeFrame:(jboolean)isResizeFrame
{
    BOOL wasDrawing = self.drawingLiveResizeFrame;
    self.drawingLiveResizeFrame = YES;
    javaDrawFrameWhileLiveResizing(self.javaRef, (jint)pixelSize.width, (jint)pixelSize.height, isResizeFrame);
    self.drawingLiveResizeFrame = wasDrawing;
}

@end

@implementation MetalDevice

- (id) init
{
    self = [super init];

    if (self)
    {
        self.layer = nil;
        self.adapter = nil;
        self.queue = nil;
        self.drawableHandle = nil;
    }

    return self;
}

@end

@interface MTLCommandQueueCache : NSObject
@property (strong, nonatomic) NSMapTable<id<MTLDevice>, id<MTLCommandQueue>> *commandQueueMap;
@end

@implementation MTLCommandQueueCache

- (instancetype)init {
    if (self = [super init]) {
        _commandQueueMap = [NSMapTable strongToStrongObjectsMapTable];  // Retains both keys and values
    }
    return self;
}

- (id<MTLCommandQueue>)commandQueueForDevice:(id<MTLDevice>)device {
    id<MTLCommandQueue> commandQueue = [_commandQueueMap objectForKey:device];
    if (!commandQueue) {
        commandQueue = [device newCommandQueue];
        [_commandQueueMap setObject:commandQueue forKey:device];
    }
    return commandQueue;
}

+ (instancetype)sharedCache {
    static MTLCommandQueueCache *cache = nil;
    static dispatch_once_t onceToken;
    dispatch_once(&onceToken, ^{
        cache = [MTLCommandQueueCache new];
    });
    return cache;
}

@end

/// Initialized from the JNI environment when the Metal device is created.
static JavaVM *jvm = nil;

static JNIEnv *resolveJNIEnvForCurrentThread() {
    JNIEnv *env;
    int envStat = jvm->GetEnv((void **)&env, SKIKO_JNI_VERSION);

    if (envStat == JNI_EDETACHED) {
        jvm->AttachCurrentThread((void **) &env, NULL);
    }

    assert(env);

    return env;
}

// One native calling function per MetalRenderer method invoked from native. Each resolves the current thread's
// JNIEnv itself, no-ops if the renderer ref is missing, caches its jmethodID in a local static on first use, calls
// the method, and clears any pending exception. Mirrors the javaXxx invokers in directXRenderer.cc. All are called
// on the AppKit main thread (observer / setBounds / main-queue callbacks).
static void javaOnOcclusionStateChanged(jobject renderer, jboolean isOccluded) {
    if (renderer == NULL) return;
    JNIEnv *env = resolveJNIEnvForCurrentThread();
    static jmethodID mid = NULL;
    if (mid == NULL) {
        jclass cls = env->GetObjectClass(renderer);
        mid = env->GetMethodID(cls, "onOcclusionStateChanged", "(Z)V");
        env->DeleteLocalRef(cls);
    }
    if (mid) env->CallVoidMethod(renderer, mid, isOccluded);
    if (env->ExceptionCheck()) { env->ExceptionDescribe(); env->ExceptionClear(); }
}

static void javaOnLiveResizeStarted(jobject renderer) {
    if (renderer == NULL) return;
    JNIEnv *env = resolveJNIEnvForCurrentThread();
    static jmethodID mid = NULL;
    if (mid == NULL) {
        jclass cls = env->GetObjectClass(renderer);
        mid = env->GetMethodID(cls, "onLiveResizeStarted", "()V");
        env->DeleteLocalRef(cls);
    }
    if (mid) env->CallVoidMethod(renderer, mid);
    if (env->ExceptionCheck()) { env->ExceptionDescribe(); env->ExceptionClear(); }
}

static void javaOnLiveResizeEnded(jobject renderer) {
    if (renderer == NULL) return;
    JNIEnv *env = resolveJNIEnvForCurrentThread();
    static jmethodID mid = NULL;
    if (mid == NULL) {
        jclass cls = env->GetObjectClass(renderer);
        mid = env->GetMethodID(cls, "onLiveResizeEnded", "()V");
        env->DeleteLocalRef(cls);
    }
    if (mid) env->CallVoidMethod(renderer, mid);
    if (env->ExceptionCheck()) { env->ExceptionDescribe(); env->ExceptionClear(); }
}

static void javaDrawFrameWhileLiveResizing(jobject renderer, jint width, jint height, jboolean isResizeFrame) {
    if (renderer == NULL) return;
    JNIEnv *env = resolveJNIEnvForCurrentThread();
    static jmethodID mid = NULL;
    if (mid == NULL) {
        jclass cls = env->GetObjectClass(renderer);
        mid = env->GetMethodID(cls, "drawFrameWhileLiveResizing", "(IIZ)V");
        env->DeleteLocalRef(cls);
    }
    if (mid) env->CallVoidMethod(renderer, mid, width, height, isResizeFrame);
    if (env->ExceptionCheck()) { env->ExceptionDescribe(); env->ExceptionClear(); }
}

/// Starts drawing the frames requested by scheduleFrameOnAppKitThread. Called when a live resize starts.
///
/// The frames are drawn when the run loop is about to sleep, which is when AppKit has no more events to handle.
/// They can't be dispatched to the main queue instead: before taking each event from its queue, AppKit can run the run
/// loop once without waiting, which would draw a frame there and block until vsync. With a running animation, AppKit
/// would then handle just one event per frame, and the window would stop following the mouse whenever many events are
/// queued.
static void startDrawingLiveResizeFrames(MetalDevice *device) {
    __weak MetalDevice *weakDevice = device;
    CFRunLoopObserverRef observer = CFRunLoopObserverCreateWithHandler(
        NULL,
        kCFRunLoopBeforeWaiting,
        /*repeats*/ true,
        /// The order must be lower than that of CoreAnimation's own observer (2000000), which commits the implicit
        /// transaction, so that the frame is presented with it.
        /*order*/ 0,
        ^(CFRunLoopObserverRef observer, CFRunLoopActivity activity) {
            MetalDevice *strongDevice = weakDevice;
            if (!strongDevice) return;
            AWTMetalLayer *layer = strongDevice.layer;
            /// Drawing a frame runs a nested run loop, which can call this observer too
            if (!layer.liveResizing || layer.drawingLiveResizeFrame) return;
            /// Clear before drawing, to let an onRender -> needRender inside drawFrameWhileLiveResizing request the
            /// next frame, sustaining the animation while the pointer is held still.
            if (!atomic_exchange(&strongDevice->frameOnAppKitThreadScheduled, false)) return;

            CGSize size = layer.drawableSize;
            if (size.width < 1 || size.height < 1) return;
            [layer drawFrameWhileLiveResizing:size isResizeFrame:false];

            /// The nested run loop may have consumed the wake-up of a frame requested while drawing
            if (atomic_load(&strongDevice->frameOnAppKitThreadScheduled)) {
                CFRunLoopWakeUp(CFRunLoopGetMain());
            }
        });
    CFRunLoopAddObserver(CFRunLoopGetMain(), observer, kCFRunLoopCommonModes);
    device.liveResizeFrameObserver = CFBridgingRelease(observer);
}

static void stopDrawingLiveResizeFrames(MetalDevice *device) {
    if (device.liveResizeFrameObserver) {
        CFRunLoopObserverInvalidate((__bridge CFRunLoopObserverRef) device.liveResizeFrameObserver);
        device.liveResizeFrameObserver = nil;
    }
}

extern "C"
{

JNIEXPORT jlong JNICALL Java_org_jetbrains_skiko_renderer_MetalRenderer_createMetalDevice(
    JNIEnv *env, jobject renderer, jlong windowPtr, jboolean transparency, jint frameBuffering, jlong adapterPtr, jlong platformInfoPtr, jboolean liveResizeEnabled)
{
    @autoreleasepool {
        env->GetJavaVM(&jvm);
        id<MTLDevice> adapter = (__bridge id<MTLDevice>) (void *) adapterPtr;

        MetalDevice *device = [MetalDevice new];

        NSObject<JAWT_SurfaceLayers>* dsi_mac = (__bridge NSObject<JAWT_SurfaceLayers> *) (void*) platformInfoPtr;

        CALayer *container = [dsi_mac windowLayer];
        [container removeAllAnimations];
        [container setAutoresizingMask: (kCALayerWidthSizable|kCALayerHeightSizable)];
        [container setNeedsDisplayOnBoundsChange: YES];

        AWTMetalLayer *layer = [AWTMetalLayer new];
        if (frameBuffering == 2 || frameBuffering == 3) {
            layer.maximumDrawableCount = frameBuffering;
        }

        [container addSublayer: layer];
        layer.javaRef = env->NewGlobalRef(renderer);

        id<MTLCommandQueue> fQueue = [MTLCommandQueueCache.sharedCache commandQueueForDevice:adapter];

        device.container = container;
        device.layer = layer;
        device.adapter = adapter;
        device.queue = fQueue;

        device.layer.device = device.adapter;
        device.layer.pixelFormat = MTLPixelFormatBGRA8Unorm;
        device.layer.contentsGravity = kCAGravityTopLeft;

        CGFloat transparent[] = { 0.0f, 0.0f, 0.0f, 0.0f };
        device.layer.backgroundColor = CGColorCreate(CGColorSpaceCreateDeviceRGB(), transparent);
        device.layer.opaque = NO;
        device.layer.framebufferOnly = NO;

        /// max inflight command buffers count matches swapchain size to avoid overcommitment
        device.inflightSemaphore = dispatch_semaphore_create(device.layer.maximumDrawableCount);

        NSWindow* window = (__bridge NSWindow*) (void *) windowPtr;
        device.occlusionObserver =
            [[NSNotificationCenter defaultCenter] addObserverForName:NSWindowDidChangeOcclusionStateNotification
                                                              object:window
                                                               queue:[NSOperationQueue mainQueue]
                                                          usingBlock:^(NSNotification * _Nonnull note) {
                BOOL isOccluded = ([window occlusionState] & NSWindowOcclusionStateVisible) == 0;
                javaOnOcclusionStateChanged(layer.javaRef, isOccluded);
            }];

        /// Track interactive live-resize state. These fire on the AppKit main thread. weakDevice avoids
        /// a device -> observer -> block -> device retain cycle. Gated by liveResizeEnabled: when
        /// disabled the observers aren't installed, so liveResizing stays NO and every path
        /// (setBounds, finishFrame, syncBoundsFromPlatformComponent, the frame loop) uses the legacy behavior.
        ///
        /// presentsWithTransaction is scoped to the whole resize session here (not per-frame): the start
        /// observer sets it YES, the end observer clears it. This is safe because during a resize the
        /// main thread is the sole presenter (setBounds + drawFrameWhileLiveResizing) and any frame that
        /// reaches the async present path in finishFrame is dropped there. The ordering below keeps
        /// presentsWithTransaction = YES a strict subset of liveResizing = YES (set liveResizing first at
        /// start, clear it last at end) so that whenever the property is YES a background straggler is
        /// already being dropped — it can never present async under YES and defer forever on a
        /// transaction that never commits. liveResizing and presentsWithTransaction are both written
        /// here on the main thread, but the readers that matter for this ordering run on other threads
        /// and can interleave between the two writes.
        if (liveResizeEnabled) {
            __weak MetalDevice *weakDevice = device;
            const NSUInteger idleDrawableCount = layer.maximumDrawableCount;
            device.liveResizeStartObserver =
                [[NSNotificationCenter defaultCenter] addObserverForName:NSWindowWillStartLiveResizeNotification
                                                                  object:window
                                                                   queue:nil
                                                              usingBlock:^(NSNotification * _Nonnull note) {
                    MetalDevice *strongDevice = weakDevice;
                    if (!strongDevice) return;
                    if (idleDrawableCount < 3) {  // Live resize needs 3 drawables to work well
                        strongDevice.layer.maximumDrawableCount = 3;
                    }
                    strongDevice.layer.liveResizing = YES;
                    strongDevice.layer.presentsWithTransaction = YES;
                    startDrawingLiveResizeFrames(strongDevice);
                    javaOnLiveResizeStarted(strongDevice.layer.javaRef);
                }];
            device.liveResizeEndObserver =
                [[NSNotificationCenter defaultCenter] addObserverForName:NSWindowDidEndLiveResizeNotification
                                                                  object:window
                                                                   queue:nil
                                                              usingBlock:^(NSNotification * _Nonnull note) {
                    MetalDevice *strongDevice = weakDevice;
                    if (!strongDevice) return;
                    stopDrawingLiveResizeFrames(strongDevice);
                    /// Clear presentsWithTransaction before liveResizing, so background frames — which
                    /// resume presenting async once liveResizing goes NO — never observe the property
                    /// as YES. This is the mirror of the start order above.
                    strongDevice.layer.presentsWithTransaction = NO;
                    strongDevice.layer.liveResizing = NO;
                    if (idleDrawableCount < 3) {  // Reset back
                        strongDevice.layer.maximumDrawableCount = idleDrawableCount;
                    }
                    javaOnLiveResizeEnded(strongDevice.layer.javaRef);
                }];
        }

        return (jlong) (__bridge_retained void *) device;
    }
}

/// Schedules a frame on the AppKit main thread. Called from Kotlin (MetalRenderer.needRender) during a live resize,
// when the background frame loop is gated off. The main thread serializes this with setBounds-driven frames, so there
// is only ever one presenter and one drawable in flight — no async present, no drawable-pool contention. The current
// pixel size is read on the main thread right before the callback, so the frame is rendered at the layer's live size.
// The frame itself is drawn by the observer added in startDrawingLiveResizeFrames.
JNIEXPORT void JNICALL Java_org_jetbrains_skiko_renderer_MetalRenderer_scheduleFrameOnAppKitThread(
    JNIEnv *env, jobject renderer, jlong devicePtr)
{
    MetalDevice *device = (__bridge MetalDevice *) (void *) devicePtr;
    atomic_store(&device->frameOnAppKitThreadScheduled, true);
    CFRunLoopWakeUp(CFRunLoopGetMain());
}

/// Runs `runnable` on the AWT event dispatch thread and blocks the caller until it completes, via
/// `sun.lwawt.macosx.LWCToolkit.invokeAndWait(Runnable, Component)`. That method spins the AppKit run loop in
/// the special mode while waiting, so a synchronous Java->AppKit call made from `runnable` is serviced instead
/// of deadlocking against the (parked) AppKit main thread — the reason we use it here rather than parking the
/// thread on a coroutine. LWCToolkit lives in a non-exported JDK package, but JNI does not perform module
/// access checks, so no `--add-opens` is required. The class (global ref) and method id are stable for the
/// JVM lifetime and cached; any exception thrown by invokeAndWait is left pending so it propagates to Kotlin.
JNIEXPORT void JNICALL Java_org_jetbrains_skiko_renderer_MetalRenderer_invokeOnEventThreadAndWait(
    JNIEnv *env, jobject renderer, jobject runnable, jobject component)
{
    static jclass lwcToolkitClass = NULL;
    static jmethodID invokeAndWaitMethodID = NULL;
    if (invokeAndWaitMethodID == NULL) {
        jclass localClass = env->FindClass("sun/lwawt/macosx/LWCToolkit");
        if (localClass == NULL) {
            return; // NoClassDefFoundError left pending -> propagates to Kotlin, which logs and skips the frame
        }
        jmethodID mid = env->GetStaticMethodID(
            localClass, "invokeAndWait", "(Ljava/lang/Runnable;Ljava/awt/Component;)V");
        if (mid == NULL) {
            env->DeleteLocalRef(localClass);
            return; // NoSuchMethodError left pending
        }
        lwcToolkitClass = (jclass) env->NewGlobalRef(localClass);
        env->DeleteLocalRef(localClass);
        invokeAndWaitMethodID = mid;
    }
    env->CallStaticVoidMethod(lwcToolkitClass, invokeAndWaitMethodID, runnable, component);
}

JNIEXPORT void JNICALL Java_org_jetbrains_skiko_renderer_MetalRenderer_resizeLayers(
    JNIEnv *env, jobject renderer, jlong devicePtr, jint x, jint y, jint width, jint height)
{
    @autoreleasepool {
        MetalDevice *device = (__bridge MetalDevice *) (void *) devicePtr;
        float scale = device.layer.contentsScale;
        CGRect frame = CGRectMake(x, y, width, height);
        CGSize drawableSize = CGSizeMake(width * scale, height * scale);
        [CATransaction begin];
        [CATransaction setValue:(id)kCFBooleanTrue forKey:kCATransactionDisableActions];
        device.layer.frame = frame;
        // to avoid warning in console:
        // CAMetalLayer ignoring invalid setDrawableSize width=0.000000 height=0.000000
        if (width > 0 && height > 0) {
            device.layer.drawableSize = drawableSize;
        }
        [CATransaction commit];
        [CATransaction flush];
    }
}

JNIEXPORT void JNICALL Java_org_jetbrains_skiko_renderer_MetalRenderer_setLayerVisible(
    JNIEnv *env, jobject renderer, jlong devicePtr, jboolean isVisible)
{
    @autoreleasepool {
        MetalDevice *device = (__bridge MetalDevice *) (void *) devicePtr;
        BOOL hidden = !isVisible;
        if (!device || !device.layer || device.layer.hidden == hidden) {
            return;
        }
        [CATransaction begin];
        [CATransaction setValue:(id)kCFBooleanTrue forKey:kCATransactionDisableActions];
        device.layer.hidden = hidden;
        [CATransaction commit];
        [CATransaction flush];
    }
}

JNIEXPORT void JNICALL Java_org_jetbrains_skiko_renderer_MetalRenderer_setContentScale(JNIEnv *env, jobject obj, jlong devicePtr, jfloat contentScale)
{
    @autoreleasepool {
        MetalDevice *device = (__bridge MetalDevice *) (void *) devicePtr;
        if (!device || !device.layer || device.layer.contentsScale == contentScale) {
            return;
        }
        [CATransaction begin];
        [CATransaction setValue:(id)kCFBooleanTrue forKey:kCATransactionDisableActions];
        assert(contentScale != 0);
        device.container.contentsScale = contentScale;
        device.layer.contentsScale = contentScale;
        [CATransaction commit];
        [CATransaction flush];
    }
}

JNIEXPORT void JNICALL Java_org_jetbrains_skiko_renderer_MetalRenderer_setDisplaySyncEnabled(JNIEnv *env, jobject obj, jlong devicePtr, jboolean enabled)
{
    @autoreleasepool {
        MetalDevice *device = (__bridge MetalDevice *) (void *) devicePtr;
        device.layer.displaySyncEnabled = enabled;
    }
}

JNIEXPORT void JNICALL Java_org_jetbrains_skiko_renderer_MetalRenderer_disposeDevice(
    JNIEnv *env, jobject renderer, jlong devicePtr)
{
    @autoreleasepool {
        MetalDevice *device = (__bridge_transfer MetalDevice *) (void *) devicePtr;
        [[NSNotificationCenter defaultCenter] removeObserver:device.occlusionObserver];
        /// These two are only installed when live resize is enabled (see createMetalDevice).
        if (device.liveResizeStartObserver) {
            [[NSNotificationCenter defaultCenter] removeObserver:device.liveResizeStartObserver];
        }
        if (device.liveResizeEndObserver) {
            [[NSNotificationCenter defaultCenter] removeObserver:device.liveResizeEndObserver];
        }
        stopDrawingLiveResizeFrames(device);
        /// javaRef is used on the AppKit main thread, possibly right now, so delete it there too. Until then, calls into
        /// the renderer are harmless, because it's already marked as disposed.
        AWTMetalLayer *layer = device.layer;
        dispatch_async(dispatch_get_main_queue(), ^{
            jobject javaRef = layer.javaRef;
            layer.javaRef = NULL;
            resolveJNIEnvForCurrentThread()->DeleteGlobalRef(javaRef);
        });
        device.layer.displaySyncEnabled = false;  // Prevents window background flashing when the window is disposed
        [device.layer removeFromSuperlayer];
    }
}

} // extern C
#endif

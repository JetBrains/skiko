#ifdef SK_METAL

#import <stdatomic.h>

@interface AWTMetalLayer : CAMetalLayer

@property jobject javaRef;

/// True when the user drags-to-resize the window.
///
/// Explicitly atomic because it can be read off the main thread.
/// It is a plain synthesized ivar, not a CoreAnimation-backed property, so reading it on the Metal scheduler thread
/// takes no CA lock and cannot block.
@property (atomic) BOOL liveResizing;

/// True while a live-resize frame is being drawn. Accessed only on the AppKit main thread.
@property (nonatomic) BOOL drawingLiveResizeFrame;

@end

@interface MetalDevice : NSObject {
@public
    /// Whether an animation-driven frame should be drawn on the AppKit main thread during a live resize.
    /// Set by scheduleFrameOnAppKitThread; cleared by liveResizeFrameObserver right before it draws the frame.
    /// Zero-inits to false. Atomic because scheduling can come from both the EDT and the main thread.
    atomic_bool frameOnAppKitThreadScheduled;
}

@property (weak) CALayer *container;
@property (strong) AWTMetalLayer *layer;
@property (strong) id<MTLDevice> adapter;
@property (strong) id<MTLCommandQueue> queue;
@property (strong) id<CAMetalDrawable> drawableHandle;
@property (strong) dispatch_semaphore_t inflightSemaphore;
@property (strong) id<NSObject> occlusionObserver;
@property (strong) id<NSObject> liveResizeStartObserver;
@property (strong) id<NSObject> liveResizeEndObserver;
/// CFRunLoopObserver that draws the frames requested by scheduleFrameOnAppKitThread. Exists only during a live resize.
@property (strong) id liveResizeFrameObserver;

@end

#endif
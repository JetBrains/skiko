#import "jawt.h"
#import "jawt_md.h"
#import <Cocoa/Cocoa.h>
#import <QuartzCore/QuartzCore.h>

extern "C"
{

JNIEXPORT jint JNICALL Java_org_jetbrains_skiko_NativeApplicationKt_getApplicationWindowCount(JNIEnv *env, jobject obj)
{
    @autoreleasepool {
        return [[[NSApplication sharedApplication] windows] count];
    }
}

// Returns one line per window of the application; used by tests to diagnose window leaks.
JNIEXPORT jstring JNICALL Java_org_jetbrains_skiko_NativeApplicationKt_getApplicationWindowsDescription(JNIEnv *env, jobject obj)
{
    @autoreleasepool {
        NSArray<NSWindow *> *windows = [[[NSApplication sharedApplication] windows] copy];
        NSMutableString *result = [NSMutableString string];
        for (NSWindow *window in windows) {
            NSRect frame = [window frame];
            [result appendFormat:@"%p %@ #%ld title=\"%@\" visible=%d key=%d main=%d level=%ld frame=(%.0f,%.0f %.0fx%.0f) releasedWhenClosed=%d contentView=%@\n",
                (__bridge void *) window,
                NSStringFromClass([window class]),
                (long) [window windowNumber],
                [window title],
                (int) [window isVisible],
                (int) [window isKeyWindow],
                (int) [window isMainWindow],
                (long) [window level],
                frame.origin.x, frame.origin.y, frame.size.width, frame.size.height,
                (int) [window isReleasedWhenClosed],
                NSStringFromClass([[window contentView] class])];
        }
        return env->NewStringUTF([result UTF8String]);
    }
}

// Returns a description of the application's activation state; used by tests to diagnose window leaks.
JNIEXPORT jstring JNICALL Java_org_jetbrains_skiko_NativeApplicationKt_getApplicationStateDescription(JNIEnv *env, jobject obj)
{
    @autoreleasepool {
        NSApplication *application = [NSApplication sharedApplication];
        NSString *result = [NSString stringWithFormat:@"active=%d hidden=%d keyWindow=%p mainWindow=%p",
            (int) [application isActive],
            (int) [application isHidden],
            (__bridge void *) [application keyWindow],
            (__bridge void *) [application mainWindow]];
        return env->NewStringUTF([result UTF8String]);
    }
}

}

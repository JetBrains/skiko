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
            [result appendFormat:@"%p %@ #%ld title=\"%@\" visible=%d level=%ld frame=(%.0f,%.0f %.0fx%.0f) releasedWhenClosed=%d contentView=%@\n",
                (__bridge void *) window,
                NSStringFromClass([window class]),
                (long) [window windowNumber],
                [window title],
                (int) [window isVisible],
                (long) [window level],
                frame.origin.x, frame.origin.y, frame.size.width, frame.size.height,
                (int) [window isReleasedWhenClosed],
                NSStringFromClass([[window contentView] class])];
        }
        return env->NewStringUTF([result UTF8String]);
    }
}

}

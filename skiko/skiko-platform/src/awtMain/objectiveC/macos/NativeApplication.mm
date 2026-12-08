#import "jawt.h"
#import "jawt_md.h"
#import <Cocoa/Cocoa.h>
#import <QuartzCore/QuartzCore.h>
#import <malloc/malloc.h>
#import <mach/mach.h>
#import <mach-o/dyld.h>
#import <mach-o/loader.h>
#import <objc/runtime.h>

// Temporary diagnostics: finding the memory locations that hold a pointer to an object.

#define SKIKO_MAX_REFERRERS 256

typedef struct {
    uintptr_t block;       // Address of the heap block, or of the segment
    size_t size;
    size_t offset;         // Offset of the pointer in the block
    uintptr_t words[4];    // The first words of the block
    const char *image;     // Image name, when found in a data segment
    char segment[17];
} SkikoReferrer;

typedef struct {
    uintptr_t target;
    int count;
    int total;
    SkikoReferrer referrers[SKIKO_MAX_REFERRERS];
} SkikoReferrerScan;

static void skikoScanRange(SkikoReferrerScan *scan, uintptr_t address, size_t size, const char *image, const char *segment) {
    if (address == scan->target) return;
    uintptr_t *words = (uintptr_t *) address;
    size_t wordCount = size / sizeof(uintptr_t);
    for (size_t i = 0; i < wordCount; i++) {
        if (words[i] != scan->target) continue;
        if ((uintptr_t) &words[i] >= (uintptr_t) scan && (uintptr_t) &words[i] < (uintptr_t) (scan + 1)) continue;
        scan->total++;
        if (scan->count >= SKIKO_MAX_REFERRERS) return;
        SkikoReferrer *referrer = &scan->referrers[scan->count++];
        referrer->block = address;
        referrer->size = size;
        referrer->offset = i * sizeof(uintptr_t);
        for (size_t j = 0; j < 4; j++) {
            referrer->words[j] = (image == NULL && j < wordCount) ? words[j] : 0;
        }
        referrer->image = image;
        referrer->segment[0] = 0;
        if (segment != NULL) {
            strncpy(referrer->segment, segment, 16);
            referrer->segment[16] = 0;
        }
        if (image == NULL) return; // One entry per heap block
    }
}

static kern_return_t skikoLocalMemoryReader(task_t task, vm_address_t address, vm_size_t size, void **localMemory) {
    *localMemory = (void *) address;
    return KERN_SUCCESS;
}

static void skikoRangeRecorder(task_t task, void *context, unsigned type, vm_range_t *ranges, unsigned count) {
    SkikoReferrerScan *scan = (SkikoReferrerScan *) context;
    for (unsigned i = 0; i < count; i++) {
        skikoScanRange(scan, ranges[i].address, ranges[i].size, NULL, NULL);
    }
}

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
        NSString *result = [NSString stringWithFormat:@"active=%d hidden=%d keyWindow=%p mainWindow=%p currentEvent=%p",
            (int) [application isActive],
            (int) [application isHidden],
            (__bridge void *) [application keyWindow],
            (__bridge void *) [application mainWindow],
            (__bridge void *) [application currentEvent]];
        return env->NewStringUTF([result UTF8String]);
    }
}

// Temporary diagnostics: posts an application-defined event that does nothing, to make the application's event
// loop handle one more event.
JNIEXPORT void JNICALL Java_org_jetbrains_skiko_NativeApplicationKt_postDummyApplicationEvent(JNIEnv *env, jobject obj)
{
    @autoreleasepool {
        NSEvent *event = [NSEvent otherEventWithType:NSEventTypeApplicationDefined
                                            location:NSZeroPoint
                                       modifierFlags:0
                                           timestamp:0
                                        windowNumber:0
                                             context:nil
                                             subtype:0
                                               data1:0
                                               data2:0];
        [[NSApplication sharedApplication] postEvent:event atStart:NO];
    }
}

// Temporary diagnostics: returns the retain count of the given object, and one line per memory location (heap
// block or writable data segment of a loaded image) that holds a pointer to it.
JNIEXPORT jstring JNICALL Java_org_jetbrains_skiko_NativeApplicationKt_getObjectReferrersDescription(JNIEnv *env, jobject obj, jlong pointer)
{
    @autoreleasepool {
        static SkikoReferrerScan scan;
        memset(&scan, 0, sizeof(scan));
        scan.target = (uintptr_t) pointer;

        NSMutableString *result = [NSMutableString string];
        [result appendFormat:@"retainCount=%ld\n", (long) CFGetRetainCount((CFTypeRef) (void *) pointer)];

        // Everything that allocates must be done before the zones are locked
        unsigned int classCount = 0;
        Class *classes = objc_copyClassList(&classCount);
        CFMutableSetRef classSet = CFSetCreateMutable(NULL, classCount, NULL);
        for (unsigned int i = 0; i < classCount; i++) {
            CFSetAddValue(classSet, (__bridge const void *) classes[i]);
        }

        vm_address_t *zones = NULL;
        unsigned int zoneCount = 0;
        malloc_get_all_zones(mach_task_self(), skikoLocalMemoryReader, &zones, &zoneCount);

        for (unsigned int i = 0; i < zoneCount; i++) {
            malloc_zone_t *zone = (malloc_zone_t *) zones[i];
            if (zone != NULL && zone->introspect != NULL && zone->introspect->force_lock != NULL) {
                zone->introspect->force_lock(zone);
            }
        }
        for (unsigned int i = 0; i < zoneCount; i++) {
            malloc_zone_t *zone = (malloc_zone_t *) zones[i];
            if (zone != NULL && zone->introspect != NULL && zone->introspect->enumerator != NULL) {
                zone->introspect->enumerator(mach_task_self(), &scan, MALLOC_PTR_IN_USE_RANGE_TYPE,
                    (vm_address_t) zone, skikoLocalMemoryReader, skikoRangeRecorder);
            }
        }
        for (unsigned int i = 0; i < zoneCount; i++) {
            malloc_zone_t *zone = (malloc_zone_t *) zones[i];
            if (zone != NULL && zone->introspect != NULL && zone->introspect->force_unlock != NULL) {
                zone->introspect->force_unlock(zone);
            }
        }

        uint32_t imageCount = _dyld_image_count();
        for (uint32_t i = 0; i < imageCount; i++) {
            const struct mach_header_64 *header = (const struct mach_header_64 *) _dyld_get_image_header(i);
            if (header == NULL || header->magic != MH_MAGIC_64) continue;
            intptr_t slide = _dyld_get_image_vmaddr_slide(i);
            const char *name = _dyld_get_image_name(i);
            const struct load_command *command = (const struct load_command *) (header + 1);
            for (uint32_t j = 0; j < header->ncmds; j++) {
                if (command->cmd == LC_SEGMENT_64) {
                    const struct segment_command_64 *segment = (const struct segment_command_64 *) command;
                    if ((segment->initprot & VM_PROT_WRITE) && (segment->initprot & VM_PROT_READ) && segment->vmsize > 0) {
                        skikoScanRange(&scan, (uintptr_t) (segment->vmaddr + slide), (size_t) segment->vmsize, name, segment->segname);
                    }
                }
                command = (const struct load_command *) ((const char *) command + command->cmdsize);
            }
        }

        [result appendFormat:@"referrers=%d\n", scan.total];
        for (int i = 0; i < scan.count; i++) {
            SkikoReferrer *referrer = &scan.referrers[i];
            if (referrer->image != NULL) {
                [result appendFormat:@"data %s %s+0x%zx\n", referrer->image, referrer->segment, referrer->offset];
                continue;
            }
            uintptr_t isa = referrer->words[0] & 0x00007ffffffffff8ULL;
            NSString *className = @"?";
            if (CFSetContainsValue(classSet, (const void *) isa)) {
                className = [NSString stringWithUTF8String:class_getName((__bridge Class) (void *) isa)];
            }
            [result appendFormat:@"heap %p size=%zu offset=%zu class=%@ words=%lx %lx %lx %lx\n",
                (void *) referrer->block, referrer->size, referrer->offset, className,
                referrer->words[0], referrer->words[1], referrer->words[2], referrer->words[3]];
            if ([className isEqualToString:@"NSEvent"]) {
                [result appendFormat:@"    %@\n", [(__bridge NSEvent *) (void *) referrer->block description]];
            }
        }

        CFRelease(classSet);
        free(classes);
        return env->NewStringUTF([result UTF8String]);
    }
}

}

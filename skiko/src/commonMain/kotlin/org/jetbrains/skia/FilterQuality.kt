package org.jetbrains.skia

@Deprecated("Use SamplingMode instead.")
enum class FilterQuality {
    /** fastest but lowest quality, typically nearest-neighbor  */
    @Deprecated("Use SamplingMode.DEFAULT instead.", ReplaceWith("SamplingMode.DEFAULT", "org.jetbrains.skia.SamplingMode"))
    NONE,

    /** typically bilerp  */
    @Deprecated("Use SamplingMode.LINEAR instead.", ReplaceWith("SamplingMode.LINEAR", "org.jetbrains.skia.SamplingMode"))
    LOW,

    /** typically bilerp + mipmaps for down-scaling  */
    @Deprecated(
        "Use linear filtering with nearest mipmap selection instead.",
        ReplaceWith(
            "FilterMipmap(FilterMode.LINEAR, MipmapMode.NEAREST)",
            "org.jetbrains.skia.FilterMipmap",
            "org.jetbrains.skia.FilterMode",
            "org.jetbrains.skia.MipmapMode",
        ),
    )
    MEDIUM,

    /** slowest but highest quality, typically bicubic or bett  */
    @Deprecated(
        "Use SamplingMode.MITCHELL instead.",
        ReplaceWith("SamplingMode.MITCHELL", "org.jetbrains.skia.SamplingMode"),
    )
    HIGH;

}

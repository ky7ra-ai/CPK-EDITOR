package com.ky7ra.cpkeditor.preview

/** Everything the viewport toggles can change. Immutable so it can be handed to the GL thread safely. */
data class ViewSettings(
    val textures: Boolean = true,
    val wireframe: Boolean = false,
    val normals: Boolean = false,
    val skeleton: Boolean = false,
    val autoRotate: Boolean = false,
    /** Mip-mapped trilinear (+ anisotropic when available) when true, nearest when false. */
    val smoothTextures: Boolean = true,
    val vertexColors: Boolean = true,
)

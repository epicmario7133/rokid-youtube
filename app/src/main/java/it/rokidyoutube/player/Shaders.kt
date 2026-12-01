package it.rokidyoutube.player

/** OpenGL ES 2 programs: all the monochrome rendering happens on the GPU, at almost no cost. */
object Shaders {
    const val VERTEX = """
uniform mat4 uPos;
attribute vec4 aPosition;
attribute vec2 aUv;
varying vec2 vUv;
void main() {
    gl_Position = uPos * aPosition;
    vUv = aUv;
}
"""

    /**
     * uStyle: 0 normal (grey levels), 1 high contrast, 2 outlines.
     * uInvert: 0 = like the video, 1 = inverted (faded during the switch).
     * The video coordinates go through the SurfaceTexture matrix (orientation, crop).
     */
    const val FRAGMENT = """
#extension GL_OES_EGL_image_external : require
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform samplerExternalOES uTex;
uniform mat4 uTexMatrix;
uniform vec2 uTexel;
uniform int uStyle;
uniform float uInvert;
uniform float uBright;
uniform vec3 uTint;
varying vec2 vUv;

float luma(vec2 uv) {
    vec3 c = texture2D(uTex, (uTexMatrix * vec4(uv, 0.0, 1.0)).xy).rgb;
    return dot(c, vec3(0.299, 0.587, 0.114));
}

float inv(float l) {
    return mix(l, 1.0 - l, uInvert);
}

void main() {
    float v;
    if (uStyle == 1) {
        // High contrast: dark tones turn off (transparent), bright ones light up.
        v = smoothstep(0.18, 0.82, inv(luma(vUv)));
    } else if (uStyle == 2) {
        // Outlines: a Sobel filter on brightness, plus a faint layer of the image for body.
        vec2 t = uTexel;
        float tl = luma(vUv + vec2(-t.x,  t.y));
        float tc = luma(vUv + vec2( 0.0,  t.y));
        float tr = luma(vUv + vec2( t.x,  t.y));
        float ml = luma(vUv + vec2(-t.x,  0.0));
        float mr = luma(vUv + vec2( t.x,  0.0));
        float bl = luma(vUv + vec2(-t.x, -t.y));
        float bc = luma(vUv + vec2( 0.0, -t.y));
        float br = luma(vUv + vec2( t.x, -t.y));
        float gx = (tr + 2.0 * mr + br) - (tl + 2.0 * ml + bl);
        float gy = (tl + 2.0 * tc + tr) - (bl + 2.0 * bc + br);
        float edge = smoothstep(0.22, 0.65, length(vec2(gx, gy)));
        v = max(edge, inv(luma(vUv)) * 0.15);
    } else {
        v = clamp((inv(luma(vUv)) - 0.04) / 0.92, 0.0, 1.0);
    }
    gl_FragColor = vec4(uTint * (v * uBright), 1.0);
}
"""

    /** Mean brightness measurement: the video shrunk to a few pixels, read by the CPU. */
    const val FRAGMENT_LUMA = """
#extension GL_OES_EGL_image_external : require
precision mediump float;
uniform samplerExternalOES uTex;
uniform mat4 uTexMatrix;
varying vec2 vUv;
void main() {
    vec3 c = texture2D(uTex, (uTexMatrix * vec4(vUv, 0.0, 1.0)).xy).rgb;
    float l = dot(c, vec3(0.299, 0.587, 0.114));
    gl_FragColor = vec4(l, l, l, 1.0);
}
"""
}

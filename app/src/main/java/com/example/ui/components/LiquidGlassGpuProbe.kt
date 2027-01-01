package com.example.ui.components

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Runtime OpenGL ES & GPU capability snapshot used alongside Android API checks so
 * Liquid Glass engine selection accounts for actual hardware/driver support rather
 * than relying solely on `Build.VERSION.SDK_INT`.
 */
data class LiquidGlassGpuInfo(
    val isProbed: Boolean = false,
    val vendor: String = "Unknown",
    val renderer: String = "Unknown",
    val glesVersionString: String = "Unknown",
    val glesMajor: Int = 0,
    val glesMinor: Int = 0,
    val shaderCompileSupported: Boolean = false,
    val supportsExternalOesTexture: Boolean = false,
    val isSoftwareRenderer: Boolean = false,
    val probeError: String? = null,
    val shaderError: String? = null
) {
    val supportsGles2: Boolean
        get() = glesMajor >= 2 && shaderCompileSupported && !isSoftwareRenderer

    val supportsGles3: Boolean
        get() = glesMajor >= 3 && shaderCompileSupported && !isSoftwareRenderer

    fun compactSummary(): String {
        val status = when {
            !isProbed -> "unprobed"
            probeError != null -> "error=$probeError"
            shaderError != null -> "shaderError=$shaderError"
            else -> "ok"
        }
        return "GPU[$vendor | $renderer | GLES $glesMajor.$glesMinor ($glesVersionString) | shader=$shaderCompileSupported | sw=$isSoftwareRenderer | $status]"
    }
}

/**
 * Crash-safe, one-shot offscreen EGL14/GLES20 capability probe.
 * Queries real driver strings (`GL_VENDOR`, `GL_RENDERER`, `GL_VERSION`) and verifies
 * optical fragment-shader compilation using a minimal 1×1 pbuffer context that is always
 * destroyed immediately after inspection.
 */
object LiquidGlassGpuProbe {

    private const val LOG_TAG = "LiquidGlass"

    private const val PROBE_VERTEX_SHADER = """
        attribute vec2 aPos;
        void main() {
            gl_Position = vec4(aPos, 0.0, 1.0);
        }
    """

    // Strictly GLSL ES 2.0/3.0/3.2 compatible optical math probe (zero reserved keywords, guarded precision).
    private const val PROBE_FRAGMENT_SHADER = """
        #ifdef GL_FRAGMENT_PRECISION_HIGH
        precision highp float;
        #else
        precision mediump float;
        #endif
        uniform vec2 uSize;
        void main() {
            vec2 safeSize = max(uSize, vec2(1.0));
            vec2 uv = gl_FragCoord.xy / safeSize;
            vec2 p = uv - vec2(0.5);
            float d = length(p);
            float rim = smoothstep(0.0, 0.25, min(uv.x, min(uv.y, min(1.0 - uv.x, 1.0 - uv.y))));
            float wave = exp(-d * 2.0) * (0.5 + 0.5 * sin(uv.x * 6.283185));
            float spec = pow(max(dot(normalize(vec2(-0.4, -0.9)), p / max(d, 0.001)), 0.0001), 3.0);
            vec3 col = mix(vec3(rim), vec3(0.55, 0.86, 1.0), clamp(wave * spec * 0.2, 0.0, 1.0));
            gl_FragColor = vec4(clamp(col, vec3(0.0), vec3(1.0)), 1.0);
        }
    """

    @Volatile
    private var cachedInfo: LiquidGlassGpuInfo? = null

    fun currentInfo(): LiquidGlassGpuInfo? = cachedInfo

    /**
     * Runs the EGL/GLES probe off the main thread once per process and caches the result.
     */
    suspend fun probeOnceAsync(): LiquidGlassGpuInfo {
        cachedInfo?.let { return it }
        return withContext(Dispatchers.Default) {
            probeOnceSync()
        }
    }

    /**
     * Synchronous probe guarded against missing EGL drivers (e.g., Robolectric/JVM or emulators
     * without hardware EGL pbuffers). Always releases EGL handles in `finally`.
     */
    fun probeOnceSync(): LiquidGlassGpuInfo {
        cachedInfo?.let { return it }
        val info = runCatching { executeEglProbe() }.getOrElse { err ->
            Log.w(LOG_TAG, "GPU probe failed safely on API ${Build.VERSION.SDK_INT}", err)
            LiquidGlassGpuInfo(
                isProbed = true,
                probeError = err.javaClass.simpleName + (err.message?.let { ": $it" } ?: "")
            )
        }
        cachedInfo = info
        Log.i(LOG_TAG, "Detected ${info.compactSummary()} on API ${Build.VERSION.SDK_INT} (${Build.MANUFACTURER} ${Build.MODEL})")
        return info
    }

    /**
     * Pure parser for `GL_VERSION` strings such as `"OpenGL ES 3.2 V@0502.0"` or `"OpenGL ES 2.0"`.
     */
    fun parseGlesMajorMinor(versionString: String?): Pair<Int, Int> {
        if (versionString.isNullOrBlank()) return 0 to 0
        val regex = Regex("""(\d+)\.(\d+)""")
        val match = regex.find(versionString) ?: return 0 to 0
        val major = match.groupValues.getOrNull(1)?.toIntOrNull() ?: 0
        val minor = match.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
        return major to minor
    }

    /**
     * Pure detector flagging CPU/software GL renderers where live heavy shader passes should
     * prefer the lightweight Canvas optical engine.
     */
    fun isLikelySoftwareRenderer(renderer: String?, vendor: String?): Boolean {
        val combined = "${renderer.orEmpty()} ${vendor.orEmpty()}".lowercase()
        return combined.contains("swiftshader") ||
            combined.contains("llvmpipe") ||
            combined.contains("softpipe") ||
            combined.contains("android emulator opengl es translator") && combined.contains("software")
    }

    private fun eglErrHex(): String = "0x" + Integer.toHexString(EGL14.eglGetError())

    private fun executeEglProbe(): LiquidGlassGpuInfo {
        var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var surface: EGLSurface = EGL14.EGL_NO_SURFACE
        var context: EGLContext = EGL14.EGL_NO_CONTEXT
        try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) {
                return LiquidGlassGpuInfo(isProbed = true, probeError = "EGL_NO_DISPLAY (${eglErrHex()})")
            }
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
                return LiquidGlassGpuInfo(isProbed = true, probeError = "eglInitialize_failed (${eglErrHex()})")
            }

            val configAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0) ||
                numConfigs[0] == 0 ||
                configs[0] == null
            ) {
                return LiquidGlassGpuInfo(isProbed = true, probeError = "eglChooseConfig_failed (${eglErrHex()})")
            }

            val contextAttribs = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
                EGL14.EGL_NONE
            )
            context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
            if (context == EGL14.EGL_NO_CONTEXT) {
                return LiquidGlassGpuInfo(isProbed = true, probeError = "eglCreateContext_failed (${eglErrHex()})")
            }

            val pbufferAttribs = intArrayOf(
                EGL14.EGL_WIDTH, 1,
                EGL14.EGL_HEIGHT, 1,
                EGL14.EGL_NONE
            )
            surface = EGL14.eglCreatePbufferSurface(display, configs[0], pbufferAttribs, 0)
            if (surface == EGL14.EGL_NO_SURFACE) {
                return LiquidGlassGpuInfo(isProbed = true, probeError = "eglCreatePbufferSurface_failed (${eglErrHex()})")
            }

            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
                return LiquidGlassGpuInfo(isProbed = true, probeError = "eglMakeCurrent_failed (${eglErrHex()})")
            }

            val vendor = GLES20.glGetString(GLES20.GL_VENDOR).orEmpty().ifBlank { "Unknown" }
            val renderer = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty().ifBlank { "Unknown" }
            val glesVersionStr = GLES20.glGetString(GLES20.GL_VERSION).orEmpty().ifBlank { "Unknown" }
            val extensions = GLES20.glGetString(GLES20.GL_EXTENSIONS).orEmpty()
            val (major, minor) = parseGlesMajorMinor(glesVersionStr)
            val shaderError = verifyMinimalShaderProgram()
            val shaderOk = shaderError == null
            val hasExternalOes = extensions.contains("GL_OES_EGL_image_external")
            val isSoftware = isLikelySoftwareRenderer(renderer, vendor)

            if (shaderError != null) {
                Log.w(LOG_TAG, "GLES optical shader probe error on $renderer: $shaderError")
            }

            return LiquidGlassGpuInfo(
                isProbed = true,
                vendor = vendor,
                renderer = renderer,
                glesVersionString = glesVersionStr,
                glesMajor = major,
                glesMinor = minor,
                shaderCompileSupported = shaderOk,
                supportsExternalOesTexture = hasExternalOes,
                isSoftwareRenderer = isSoftware,
                shaderError = shaderError
            )
        } finally {
            if (display != EGL14.EGL_NO_DISPLAY) {
                runCatching {
                    EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                }
                if (surface != EGL14.EGL_NO_SURFACE) {
                    runCatching { EGL14.eglDestroySurface(display, surface) }
                }
                if (context != EGL14.EGL_NO_CONTEXT) {
                    runCatching { EGL14.eglDestroyContext(display, context) }
                }
                runCatching { EGL14.eglTerminate(display) }
            }
        }
    }

    /** Returns null when compile & link succeeded, otherwise the driver error message. */
    private fun verifyMinimalShaderProgram(): String? {
        val vs = GLES20.glCreateShader(GLES20.GL_VERTEX_SHADER)
        val fs = GLES20.glCreateShader(GLES20.GL_FRAGMENT_SHADER)
        val program = GLES20.glCreateProgram()
        return try {
            if (vs == 0 || fs == 0 || program == 0) {
                return "glCreateShader/Program returned 0 (glErr=0x${Integer.toHexString(GLES20.glGetError())})"
            }
            GLES20.glShaderSource(vs, PROBE_VERTEX_SHADER)
            GLES20.glCompileShader(vs)
            val vsStatus = IntArray(1)
            GLES20.glGetShaderiv(vs, GLES20.GL_COMPILE_STATUS, vsStatus, 0)
            if (vsStatus[0] == 0) {
                val info = GLES20.glGetShaderInfoLog(vs).orEmpty().trim()
                return "VS compile failed: ${info.ifBlank { "unknown" }}"
            }

            GLES20.glShaderSource(fs, PROBE_FRAGMENT_SHADER)
            GLES20.glCompileShader(fs)
            val fsStatus = IntArray(1)
            GLES20.glGetShaderiv(fs, GLES20.GL_COMPILE_STATUS, fsStatus, 0)
            if (fsStatus[0] == 0) {
                val info = GLES20.glGetShaderInfoLog(fs).orEmpty().trim()
                return "FS compile failed: ${info.ifBlank { "unknown" }}"
            }

            GLES20.glAttachShader(program, vs)
            GLES20.glAttachShader(program, fs)
            GLES20.glLinkProgram(program)
            val linkStatus = IntArray(1)
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0)
            if (linkStatus[0] == 0) {
                val info = GLES20.glGetProgramInfoLog(program).orEmpty().trim()
                return "Program link failed: ${info.ifBlank { "unknown" }}"
            }
            null
        } finally {
            if (program != 0) GLES20.glDeleteProgram(program)
            if (vs != 0) GLES20.glDeleteShader(vs)
            if (fs != 0) GLES20.glDeleteShader(fs)
        }
    }

    /** Visible strictly to unit tests for deterministic state resets. */
    internal fun resetForTests() {
        cachedInfo = null
    }
}

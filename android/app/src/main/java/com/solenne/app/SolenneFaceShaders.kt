package com.solenne.app

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ShaderBrush
import java.util.Calendar

/**
 * Native AGSL (Android 13+ / API 33+) GPU shader backgrounds for Solenne Faces.
 *
 * - Runs 100% natively on RenderThread/GPU with zero WebView overhead.
 * - On Android 10–12 (API < 33) or if a shader fails compilation on an exotic GPU driver,
 *   SolenneFacesViewer automatically falls back to Direct WebView for the same HTML file.
 */
internal object SolenneFaceShaders {

    /**
     * Maps a preset background entryPath (or filename) to a native AGSL shader ID, or null
     * if this background should render via Direct WebView (e.g. 2D Canvas pixel-art scenes).
     */
    fun resolveShaderId(entryPath: String?): String? {
        if (entryPath.isNullOrBlank()) return null
        val lower = entryPath.lowercase(java.util.Locale.US)
        return when {
            lower.contains("fluid_morph") -> "fluid_morph"
            lower.contains("aurora") -> "aurora"
            lower.contains("gradient_waves") -> "gradient_waves"
            lower.contains("light_rays") -> "light_rays"
            lower.contains("18 orb") || lower.endsWith("/orb.html") -> "orb"
            lower.contains("holo_mosaic") -> "holo_mosaic"
            lower.contains("ghost_fibers") -> "ghost_fibers"
            lower.contains("topography") -> "topography"
            lower.contains("ink_ridges") -> "ink_ridges"
            lower.contains("weather_sky") -> "weather_sky"
            else -> null
        }
    }

    fun isAgslSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun shaderSourceFor(shaderId: String): String? = when (shaderId) {
        "fluid_morph" -> AGSL_FLUID_MORPH
        "aurora" -> AGSL_AURORA
        "gradient_waves" -> AGSL_GRADIENT_WAVES
        "light_rays" -> AGSL_LIGHT_RAYS
        "orb" -> AGSL_ORB
        "holo_mosaic" -> AGSL_HOLO_MOSAIC
        "ghost_fibers" -> AGSL_GHOST_FIBERS
        "topography" -> AGSL_TOPOGRAPHY
        "ink_ridges" -> AGSL_INK_RIDGES
        "weather_sky" -> AGSL_WEATHER_SKY
        else -> null
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 1. Fluid Morph — Organic editorial obsidian & warm silver silk waves
    // ─────────────────────────────────────────────────────────────────────────
    private const val AGSL_FLUID_MORPH = """
        uniform float2 iResolution;
        uniform float iTime;

        float hash(float2 p) {
            return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453123);
        }
        float noise(float2 p) {
            float2 i = floor(p);
            float2 f = fract(p);
            float2 u = f * f * (3.0 - 2.0 * f);
            return mix(
                mix(hash(i + float2(0.0, 0.0)), hash(i + float2(1.0, 0.0)), u.x),
                mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), u.x),
                u.y
            );
        }
        float fbm(float2 p) {
            float v = 0.0;
            float a = 0.5;
            float2x2 rot = float2x2(0.8, 0.6, -0.6, 0.8);
            for (int i = 0; i < 4; i++) {
                v += a * noise(p);
                p = rot * p * 2.02;
                a *= 0.5;
            }
            return v;
        }
        half4 main(float2 fragCoord) {
            float2 uv = (fragCoord - 0.5 * iResolution) / min(iResolution.x, iResolution.y);
            float t = iTime * 0.16;
            float2 q = float2(fbm(uv * 1.4 + float2(t, t * 0.6)), fbm(uv * 1.4 + float2(-t * 0.5, t * 0.8)));
            float f = fbm(uv * 1.8 + 1.6 * q + float2(0.0, -t * 0.4));
            float3 colA = float3(0.04, 0.045, 0.065);
            float3 colB = float3(0.16, 0.22, 0.34);
            float3 colC = float3(0.58, 0.46, 0.38);
            float3 colD = float3(0.86, 0.84, 0.80);
            float3 col = mix(colA, colB, smoothstep(0.15, 0.62, f));
            col = mix(col, colC, smoothstep(0.45, 0.85, q.x));
            col = mix(col, colD, smoothstep(0.72, 0.98, f * q.y * 1.65) * 0.42);
            float vig = 1.0 - dot(uv * 0.58, uv * 0.58);
            col *= clamp(vig, 0.35, 1.0);
            return half4(half3(col), 1.0);
        }
    """

    // ─────────────────────────────────────────────────────────────────────────
    // 2. Aurora — Flowing silk curtains over deep polar night sky
    // ─────────────────────────────────────────────────────────────────────────
    private const val AGSL_AURORA = """
        uniform float2 iResolution;
        uniform float iTime;

        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / iResolution;
            float2 p = uv * 2.0 - 1.0;
            p.x *= iResolution.x / max(iResolution.y, 1.0);
            float t = iTime * 0.25;

            float3 sky = mix(float3(0.02, 0.03, 0.07), float3(0.05, 0.08, 0.14), 1.0 - uv.y);
            float3 aurora = float3(0.0);

            for (int i = 0; i < 4; i++) {
                float fi = float(i);
                float wave = sin(p.x * (1.3 + fi * 0.45) + t * (0.9 + fi * 0.2) + fi * 1.7) * 0.28
                           + cos(p.x * (2.6 - fi * 0.3) - t * 0.6 + fi) * 0.12;
                float yDist = abs(p.y - wave - 0.05 + fi * 0.08);
                float band = exp(-yDist * (5.0 + fi * 1.4));
                float shimmer = 0.65 + 0.35 * sin(p.x * 7.0 + t * 2.0 + fi * 2.3);
                float3 c = mix(float3(0.12, 0.85, 0.68), float3(0.42, 0.38, 0.95), clamp(uv.x * 0.85 + fi * 0.18, 0.0, 1.0));
                aurora += c * band * shimmer * 0.34;
            }
            float3 col = sky + aurora;
            col = 1.0 - exp(-col * 1.15);
            return half4(half3(col), 1.0);
        }
    """

    // ─────────────────────────────────────────────────────────────────────────
    // 3. Gradient Waves — Smooth layered silk sine horizons
    // ─────────────────────────────────────────────────────────────────────────
    private const val AGSL_GRADIENT_WAVES = """
        uniform float2 iResolution;
        uniform float iTime;

        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / iResolution;
            float t = iTime * 0.32;
            float3 base = mix(float3(0.04, 0.05, 0.09), float3(0.12, 0.09, 0.18), uv.y);

            float w1 = 0.36 + 0.08 * sin(uv.x * 4.2 + t) + 0.03 * cos(uv.x * 8.0 - t * 0.7);
            float w2 = 0.56 + 0.09 * sin(uv.x * 3.4 - t * 0.85 + 1.2) + 0.03 * sin(uv.x * 6.5 + t);
            float w3 = 0.74 + 0.07 * cos(uv.x * 5.0 + t * 0.6 + 2.4);

            float3 c1 = float3(0.18, 0.26, 0.44);
            float3 c2 = float3(0.46, 0.28, 0.42);
            float3 c3 = float3(0.76, 0.48, 0.36);

            float3 col = base;
            col = mix(col, c1, smoothstep(w1 - 0.14, w1 + 0.14, uv.y) * 0.75);
            col = mix(col, c2, smoothstep(w2 - 0.14, w2 + 0.14, uv.y) * 0.68);
            col = mix(col, c3, smoothstep(w3 - 0.16, w3 + 0.16, uv.y) * 0.52);
            return half4(half3(col), 1.0);
        }
    """

    // ─────────────────────────────────────────────────────────────────────────
    // 4. Light Rays — Volumetric diagonal shafts in obsidian haze
    // ─────────────────────────────────────────────────────────────────────────
    private const val AGSL_LIGHT_RAYS = """
        uniform float2 iResolution;
        uniform float iTime;

        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / iResolution;
            float2 src = float2(0.18, -0.15);
            float2 d = uv - src;
            float angle = atan(d.y, d.x);
            float dist = length(d);
            float t = iTime * 0.28;

            float rays = 0.0;
            rays += pow(0.5 + 0.5 * sin(angle * 11.0 + t), 3.0) * 0.45;
            rays += pow(0.5 + 0.5 * sin(angle * 19.0 - t * 0.7 + 1.4), 4.0) * 0.35;
            rays += pow(0.5 + 0.5 * cos(angle * 7.0 + t * 0.45), 2.0) * 0.30;

            float atten = exp(-dist * 1.15);
            float3 bg = mix(float3(0.03, 0.035, 0.05), float3(0.08, 0.09, 0.13), 1.0 - uv.y);
            float3 beam = float3(0.96, 0.90, 0.78) * rays * atten * 0.85;
            float3 col = bg + beam;
            return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
        }
    """

    // ─────────────────────────────────────────────────────────────────────────
    // 5. Orb — Minimalist breathing luminous glass sphere
    // ─────────────────────────────────────────────────────────────────────────
    private const val AGSL_ORB = """
        uniform float2 iResolution;
        uniform float iTime;

        half4 main(float2 fragCoord) {
            float2 uv = (fragCoord - 0.5 * iResolution) / min(iResolution.x, iResolution.y);
            float t = iTime * 0.45;
            float2 center = float2(sin(t * 0.5) * 0.06, cos(t * 0.4) * 0.04);
            float2 p = uv - center;
            float r = length(p);
            float radius = 0.38 + 0.025 * sin(t);

            float3 bg = float3(0.03, 0.032, 0.042);
            float halo = exp(-abs(r - radius) * 7.5) * 0.55 + exp(-r * 2.4) * 0.32;
            float rim = smoothstep(radius + 0.015, radius - 0.015, r) * smoothstep(radius - 0.16, radius, r);
            float angle = atan(p.y, p.x);
            float3 tint = mix(float3(0.55, 0.76, 1.0), float3(0.95, 0.72, 0.58), 0.5 + 0.5 * sin(angle + t));
            float3 inner = tint * smoothstep(radius + 0.02, 0.0, r) * 0.28;
            float3 col = bg + tint * halo * 0.65 + float3(0.98, 0.97, 0.95) * rim * 0.42 + inner;
            return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
        }
    """

    // ─────────────────────────────────────────────────────────────────────────
    // 6. Holo Mosaic — Subtle iridescent geometric glass tiles
    // ─────────────────────────────────────────────────────────────────────────
    private const val AGSL_HOLO_MOSAIC = """
        uniform float2 iResolution;
        uniform float iTime;

        float hash2(float2 p) {
            return fract(sin(dot(p, float2(41.2, 289.7))) * 43758.5453);
        }
        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / min(iResolution.x, iResolution.y);
            float2 grid = uv * 9.0;
            float2 cell = floor(grid);
            float2 f = fract(grid);
            float h = hash2(cell);
            float phase = iTime * 0.55 + h * 6.2831 + (cell.x + cell.y) * 0.25;
            float3 irid = 0.5 + 0.5 * cos(phase + float3(0.0, 2.1, 4.2));
            float bevel = smoothstep(0.0, 0.08, f.x) * smoothstep(1.0, 0.92, f.x)
                        * smoothstep(0.0, 0.08, f.y) * smoothstep(1.0, 0.92, f.y);
            float lum = 0.08 + 0.16 * (0.5 + 0.5 * sin(phase * 0.7));
            float3 col = mix(float3(0.04, 0.045, 0.06), irid * 0.42 + float3(0.07), bevel * (0.45 + lum));
            return half4(half3(col), 1.0);
        }
    """

    // ─────────────────────────────────────────────────────────────────────────
    // 7. Ghost Fibers — Fine luminous silk filaments on obsidian
    // ─────────────────────────────────────────────────────────────────────────
    private const val AGSL_GHOST_FIBERS = """
        uniform float2 iResolution;
        uniform float iTime;

        half4 main(float2 fragCoord) {
            float2 uv = (fragCoord - 0.5 * iResolution) / min(iResolution.x, iResolution.y);
            float t = iTime * 0.35;
            float3 col = float3(0.03, 0.032, 0.04);
            for (int i = 0; i < 6; i++) {
                float fi = float(i);
                float y = 0.34 * sin(uv.x * (2.2 + fi * 0.45) + t * (0.7 + fi * 0.12) + fi * 1.1)
                        + 0.12 * cos(uv.x * 5.0 - t * 0.5 + fi);
                float d = abs(uv.y - y);
                float line = exp(-d * 42.0) * 0.38 + exp(-d * 9.0) * 0.08;
                float3 tint = mix(float3(0.78, 0.84, 0.96), float3(0.92, 0.85, 0.76), fi / 5.0);
                col += tint * line;
            }
            return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
        }
    """

    // ─────────────────────────────────────────────────────────────────────────
    // 8. Topography — Crisp animated monochrome contour lines
    // ─────────────────────────────────────────────────────────────────────────
    private const val AGSL_TOPOGRAPHY = """
        uniform float2 iResolution;
        uniform float iTime;

        float hash(float2 p) {
            return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453);
        }
        float noise(float2 p) {
            float2 i = floor(p);
            float2 f = fract(p);
            float2 u = f * f * (3.0 - 2.0 * f);
            return mix(
                mix(hash(i), hash(i + float2(1.0, 0.0)), u.x),
                mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), u.x),
                u.y
            );
        }
        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / min(iResolution.x, iResolution.y);
            float t = iTime * 0.08;
            float h = noise(uv * 2.4 + float2(t, t * 0.4)) * 0.65
                    + noise(uv * 5.0 - float2(t * 0.6, 0.0)) * 0.35;
            float bands = fract(h * 11.0);
            float contour = smoothstep(0.06, 0.0, abs(bands - 0.5));
            float3 bg = mix(float3(0.05, 0.055, 0.065), float3(0.09, 0.095, 0.11), h);
            float3 col = bg + float3(0.78, 0.77, 0.73) * contour * 0.26;
            return half4(half3(col), 1.0);
        }
    """

    // ─────────────────────────────────────────────────────────────────────────
    // 9. Ink Ridges — Editorial sumi-e layered mountain silhouettes
    // ─────────────────────────────────────────────────────────────────────────
    private const val AGSL_INK_RIDGES = """
        uniform float2 iResolution;
        uniform float iTime;

        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / iResolution;
            float t = iTime * 0.06;
            float3 sky = mix(float3(0.14, 0.14, 0.15), float3(0.05, 0.055, 0.065), uv.y);
            float3 col = sky;
            for (int i = 0; i < 5; i++) {
                float fi = float(i);
                float baseY = 0.32 + fi * 0.125;
                float ridge = baseY
                    + 0.065 * sin(uv.x * (3.2 + fi * 1.1) + t * (1.0 + fi * 0.3) + fi * 2.1)
                    + 0.03 * cos(uv.x * (7.5 + fi * 1.8) - t * 0.5 + fi);
                float mask = smoothstep(ridge - 0.008, ridge + 0.008, uv.y);
                float mist = exp(-abs(uv.y - ridge) * 18.0) * 0.12;
                float shade = 0.12 - fi * 0.018;
                col = mix(col, float3(shade, shade * 1.02, shade * 1.08), mask);
                col += float3(0.75, 0.73, 0.68) * mist * (1.0 - fi * 0.14);
            }
            return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
        }
    """

    // ─────────────────────────────────────────────────────────────────────────
    // 10. Weather Sky — Live 24h time-of-day + WMO weather atmospheric shader
    // ─────────────────────────────────────────────────────────────────────────
    private const val AGSL_WEATHER_SKY = """
        uniform float2 iResolution;
        uniform float iTime;
        uniform float iHour;      // 0..24 local fractional hour
        uniform float iWeather;   // 0=clear, 1=cloudy, 2=rain/storm, 3=snow/fog

        float hash(float2 p) {
            return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453);
        }
        float noise(float2 p) {
            float2 i = floor(p);
            float2 f = fract(p);
            float2 u = f * f * (3.0 - 2.0 * f);
            return mix(
                mix(hash(i), hash(i + float2(1.0, 0.0)), u.x),
                mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), u.x),
                u.y
            );
        }
        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / iResolution;
            float t = iTime * 0.12;

            // Smooth 24h daylight curve
            float dayAmt = smoothstep(5.5, 8.5, iHour) * (1.0 - smoothstep(17.5, 20.5, iHour));
            float twilight = max(
                smoothstep(4.5, 6.5, iHour) * (1.0 - smoothstep(6.5, 8.5, iHour)),
                smoothstep(17.0, 18.8, iHour) * (1.0 - smoothstep(18.8, 20.8, iHour))
            );

            float3 nightTop = float3(0.025, 0.035, 0.075);
            float3 nightBot = float3(0.06, 0.08, 0.14);
            float3 dayTop   = float3(0.16, 0.34, 0.58);
            float3 dayBot   = float3(0.44, 0.62, 0.78);
            float3 duskTop  = float3(0.14, 0.16, 0.30);
            float3 duskBot  = float3(0.76, 0.44, 0.32);

            float3 topC = mix(nightTop, dayTop, dayAmt);
            float3 botC = mix(nightBot, dayBot, dayAmt);
            topC = mix(topC, duskTop, twilight * 0.75);
            botC = mix(botC, duskBot, twilight * 0.85);

            // Overcast / rain desaturation
            float stormAmt = smoothstep(0.5, 2.0, iWeather);
            topC = mix(topC, float3(0.10, 0.12, 0.15), stormAmt * 0.65);
            botC = mix(botC, float3(0.20, 0.22, 0.26), stormAmt * 0.65);

            float3 col = mix(topC, botC, smoothstep(0.0, 1.0, uv.y));

            // Soft drifting clouds
            float c1 = noise(uv * float2(3.2, 2.2) + float2(t * 0.6, 0.0));
            float c2 = noise(uv * float2(6.5, 4.0) + float2(t * 1.1, 1.3));
            float cloud = smoothstep(0.45 - stormAmt * 0.18, 0.88, c1 * 0.65 + c2 * 0.35);
            float3 cloudCol = mix(float3(0.22, 0.26, 0.34), float3(0.92, 0.90, 0.86), dayAmt * (1.0 - stormAmt * 0.5));
            col = mix(col, cloudCol, cloud * (0.28 + stormAmt * 0.34) * (1.0 - uv.y * 0.45));

            // Subtle stars on clear nights
            if (dayAmt < 0.35 && stormAmt < 0.4) {
                float2 sGrid = floor(fragCoord / 3.0);
                float st = hash(sGrid);
                if (st > 0.9965) {
                    float twinkle = 0.55 + 0.45 * sin(iTime * 2.0 + st * 90.0);
                    col += float3(0.92, 0.94, 1.0) * twinkle * (1.0 - dayAmt * 2.5) * (1.0 - uv.y * 0.7);
                }
            }
            return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
        }
    """
}

/**
 * Renders a native AGSL RuntimeShader at display refresh rate when active.
 * Returns false via [onCompileFailed] if the GPU driver rejects the shader so the
 * caller can seamlessly fall back to Direct WebView.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun AgslShaderBackground(
    shaderId: String,
    isActive: Boolean,
    weatherCode: Int,
    modifier: Modifier = Modifier,
    onCompileFailed: () -> Unit = {},
) {
    val shader = remember(shaderId) {
        val src = SolenneFaceShaders.shaderSourceFor(shaderId)
        if (src == null) null else runCatching { RuntimeShader(src) }.getOrNull()
    }

    LaunchedEffect(shaderId, shader) {
        if (shader == null) onCompileFailed()
    }
    if (shader == null) return

    var elapsedSec by remember(shaderId) { mutableFloatStateOf(0f) }

    LaunchedEffect(shaderId, isActive) {
        if (!isActive) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (lastNs != 0L) {
                    val dt = ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.1f)
                    elapsedSec = (elapsedSec + dt) % 3600f
                }
                lastNs = frameNs
            }
        }
    }

    val brush = remember(shader) { ShaderBrush(shader) }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        shader.setFloatUniform("iResolution", w, h)
        shader.setFloatUniform("iTime", elapsedSec)
        if (shaderId == "weather_sky") {
            val cal = Calendar.getInstance()
            val hourFrac = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60f
            val weatherBucket = when {
                weatherCode in 51..67 || weatherCode in 80..82 || weatherCode >= 95 -> 2f
                weatherCode in 71..77 || weatherCode in 85..86 || weatherCode in 45..48 -> 3f
                weatherCode in 2..3 -> 1f
                else -> 0f
            }
            shader.setFloatUniform("iHour", hourFrac)
            shader.setFloatUniform("iWeather", weatherBucket)
        }
        drawRect(brush = brush)
    }
}

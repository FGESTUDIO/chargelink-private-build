package my.fgestudio.chargelink.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Real-time AGSL optical Liquid Glass refraction shader for Android 13+ (API 33+).
 *
 * Computes a rounded-box signed distance field (SDF), refracts the rendered surface along a
 * curved lens bevel with subtle chromatic RGB dispersion, and paints an angle-aware Fresnel
 * specular rim plus an interactive touch catchlight.
 *
 * Optical lens & SDF formulation inspired by Kyant0/AndroidLiquidGlass (Apache-2.0) and
 * Inigo Quilez's 2D rounded-box SDF. Gracefully no-ops on Android 8–12 (API 26–32).
 */
private const val LIQUID_GLASS_AGSL = """
uniform shader content;
uniform float2 resolution;
uniform float cornerRadius;
uniform float bezelWidth;
uniform float refractionStrength;
uniform float dispersion;
uniform float specularStrength;
uniform float2 touchPos;
uniform float touchStrength;

float roundedBoxSdf(float2 p, float2 halfSize, float r) {
    float2 q = abs(p) - halfSize + float2(r);
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
}

float2 sdfNormal(float2 p, float2 halfSize, float r) {
    float eps = 1.0;
    float dx = roundedBoxSdf(p + float2(eps, 0.0), halfSize, r) - roundedBoxSdf(p - float2(eps, 0.0), halfSize, r);
    float dy = roundedBoxSdf(p + float2(0.0, eps), halfSize, r) - roundedBoxSdf(p - float2(0.0, eps), halfSize, r);
    float len = max(length(float2(dx, dy)), 0.0001);
    return float2(dx, dy) / len;
}

half4 main(float2 fragCoord) {
    float2 halfSize = resolution * 0.5;
    float2 centered = fragCoord - halfSize;
    float r = min(cornerRadius, min(halfSize.x, halfSize.y));
    float d = roundedBoxSdf(centered, halfSize, r);

    if (d > 0.5) {
        return content.eval(fragCoord);
    }

    float rimT = clamp(1.0 + d / max(bezelWidth, 1.0), 0.0, 1.0);
    float lensCurve = rimT * rimT * (3.0 - 2.0 * rimT);
    float2 normal = sdfNormal(centered, halfSize, r);

    // Optical refraction pushes rim samples slightly inward along the curved bezel normal
    float2 refractOffset = -normal * (lensCurve * refractionStrength);

    // Interactive tactile gel bulge toward the finger when pressed/dragged
    float touchGlow = 0.0;
    if (touchStrength > 0.01) {
        float2 toTouch = fragCoord - touchPos;
        float dist = length(toTouch);
        float radius = max(min(resolution.x, resolution.y) * 0.72, 48.0);
        float falloff = clamp(1.0 - dist / radius, 0.0, 1.0);
        float bulge = falloff * falloff * touchStrength;
        refractOffset += (toTouch / max(dist, 1.0)) * (bulge * 2.2);
        touchGlow = bulge * 0.16;
    }

    float2 sampleCoord = clamp(fragCoord + refractOffset, float2(0.5), resolution - float2(0.5));
    float2 dispVec = normal * (lensCurve * dispersion);

    half4 cR = content.eval(clamp(sampleCoord + dispVec, float2(0.5), resolution - float2(0.5)));
    half4 cG = content.eval(sampleCoord);
    half4 cB = content.eval(clamp(sampleCoord - dispVec, float2(0.5), resolution - float2(0.5)));

    // Preserve strict premultiplied alpha invariant (rgb <= a) to avoid bright rim compositing artifacts
    half3 dispersedRgb = clamp(half3(cR.r, cG.g, cB.b), half3(0.0), half3(cG.a));

    // Angle-aware top-left optical rim specular reflection (clamp base >= 0.0001 for GPU pow portability)
    float2 lightDir = normalize(float2(-0.55, -0.83));
    float directional = pow(clamp(dot(normal, lightDir) * 0.5 + 0.5, 0.0001, 1.0), 2.2);
    float edgeBand = smoothstep(0.55, 1.0, rimT);
    float fresnel = edgeBand * (0.28 + 0.72 * directional) * specularStrength;

    half3 lit = dispersedRgb + half3(fresnel + touchGlow) * cG.a;
    return half4(clamp(lit, half3(0.0), half3(cG.a)), cG.a);
}
"""

/**
 * Applies a real-time GPU AGSL Liquid Glass optical lens effect on Android 13+ (API 33+).
 * Falls back cleanly to unmodified Modifier on API 26–32 or if the GPU rejects shader compilation.
 */
@Composable
fun Modifier.liquidOpticalRefraction(
    cornerRadius: Dp = 26.dp,
    bezelWidth: Dp = 14.dp,
    refractionStrength: Float = 3.2f,
    dispersion: Float = 0.85f,
    specularStrength: Float = 0.22f,
    touchPosition: () -> Offset = { Offset.Unspecified },
    touchStrength: () -> Float = { 0f },
    enabled: Boolean = true,
): Modifier {
    if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        return this
    }
    val shader = remember { createLiquidShaderOrNull() } ?: return this
    return this.graphicsLayer {
        if (size.width < 12f || size.height < 12f) return@graphicsLayer
        runCatching {
            val pos = touchPosition()
            val strength = touchStrength().coerceIn(0f, 1f)
            shader.setFloatUniform("resolution", size.width, size.height)
            shader.setFloatUniform("cornerRadius", cornerRadius.toPx())
            shader.setFloatUniform("bezelWidth", bezelWidth.toPx())
            shader.setFloatUniform("refractionStrength", refractionStrength)
            shader.setFloatUniform("dispersion", dispersion)
            shader.setFloatUniform("specularStrength", specularStrength)
            val tx = if (pos == Offset.Unspecified) size.width * 0.5f else pos.x
            val ty = if (pos == Offset.Unspecified) size.height * 0.5f else pos.y
            shader.setFloatUniform("touchPos", tx, ty)
            shader.setFloatUniform("touchStrength", strength)
            renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
                .asComposeRenderEffect()
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createLiquidShaderOrNull(): RuntimeShader? = runCatching {
    RuntimeShader(LIQUID_GLASS_AGSL)
}.getOrNull()

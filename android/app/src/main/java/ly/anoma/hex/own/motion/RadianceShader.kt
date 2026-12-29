package ly.anoma.hex.own

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RuntimeShader
import androidx.annotation.RequiresApi

@RequiresApi(33)
internal class RadianceShader : RadiancePainter {
    private val effect = RuntimeShader(SOURCE)
    private val brush = Paint().apply { shader = effect }

    override fun paint(canvas: Canvas, width: Float, height: Float, dp: Float, tint: Int,
                       light: FloatArray, radius: Float, rainbow: Float, center: Float, spot: Float, corner: Float) {
        effect.setFloatUniform("size", width, height, dp)
        effect.setFloatUniform("leftHeights", light[0], light[1], light[2])
        effect.setFloatUniform("rightHeights", light[3], light[4], light[5])
        effect.setFloatUniform("phase", radius, rainbow, center, spot)
        effect.setFloatUniform("corner", corner)
        effect.setColorUniform("tint", tint)
        canvas.drawRect(0f, 0f, width, height, brush)
    }

    private companion object {
        const val SOURCE = """
            uniform float3 size;
            uniform float3 leftHeights;
            uniform float3 rightHeights;
            uniform float4 phase;
            uniform float corner;
            layout(color) uniform half4 tint;

            half4 main(float2 p) {
                float x = p.x / size.x;
                float y = 1.0 - p.y / size.y;
                float u = 5.0 * x;
                float h = mix(leftHeights.x, leftHeights.y, smoothstep(0.0, 1.0, u));
                h = mix(h, leftHeights.z, smoothstep(1.0, 2.0, u));
                h = mix(h, rightHeights.x, smoothstep(2.0, 3.0, u));
                h = mix(h, rightHeights.y, smoothstep(3.0, 4.0, u));
                h = mix(h, rightHeights.z, smoothstep(4.0, 5.0, u));
                float edge = smoothstep(0.0, 0.18, phase.x - abs(x - phase.z));
                float z = y / h;
                // The field is open at the top. Its lower outline carries light through both corners and up the sides.
                float2 q = float2(abs(p.x - 0.5 * size.x) - 0.5 * size.x + corner, corner - size.y + p.y);
                float inside = corner - length(max(q, 0.0)) - min(max(q.x, q.y), 0.0);
                float cover = clamp(inside + 0.5, 0.0, 1.0);
                float n = inside / (5.0 * size.z);
                float rim = exp(-n * n) * (1.0 - smoothstep(0.2, 1.0, y));
                float body = exp(-3.1 * z * z);
                float a = cover * edge * 0.96 * (1.0 - (1.0 - body) * (1.0 - 0.9 * rim));
                float offset = x - phase.w;
                float focus = exp(-12.0 * offset * offset);
                float s = (x - phase.z) / max(0.4, phase.x * 1.65) + 0.5;
                float3 blue = float3(0.20,0.51,1.0);
                float3 rgb = mix(blue, float3(1.0,0.31,0.29), smoothstep(0.13,0.38,s));
                rgb = mix(rgb, float3(1.0,0.88,0.08), smoothstep(0.38,0.5,s));
                rgb = mix(rgb, float3(0.13,0.79,0.43), smoothstep(0.5,0.66,s));
                rgb = mix(rgb, blue, smoothstep(0.66,0.84,s));
                rgb = mix(float3(tint.rgb), rgb, phase.y * (0.55 + 0.45 * focus));

                float2 pitch = float2(4.6, 2.3);
                float2 grid = float2(p.x, size.y - p.y) / (size.z * pitch);
                grid.x += 0.5 * mod(floor(grid.y), 2.0);
                float d = length((fract(grid) - 0.5) * pitch) * size.z;
                float r = (0.23 + 0.86 * focus) * size.z;
                float dots = (1.0 - smoothstep(r - 0.5, r + 0.5, d)) * a * (0.12 + 0.86 * focus);
                return half4(rgb * a * (1.0 - dots) + dots, a + dots * (1.0 - a));
            }
        """
    }
}

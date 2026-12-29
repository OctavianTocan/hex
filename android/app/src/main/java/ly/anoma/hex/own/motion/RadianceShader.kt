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
                       light: FloatArray, spread: Float, rainbow: Float, drift: Float, sweep: Float) {
        effect.setFloatUniform("size", width, height, dp)
        effect.setFloatUniform("leftHeights", light[0], light[1], light[2])
        effect.setFloatUniform("rightHeights", light[3], light[4], light[5])
        effect.setFloatUniform("phase", spread, rainbow, drift, sweep)
        effect.setColorUniform("tint", tint)
        canvas.drawRect(0f, 0f, width, height, brush)
    }

    private companion object {
        const val SOURCE = """
            uniform float3 size;
            uniform float3 leftHeights;
            uniform float3 rightHeights;
            uniform float4 phase;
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
                float radius = 0.06 + 0.63 * phase.x;
                float edge = 1.0 - smoothstep(radius - 0.18, radius, abs(x - 0.5));
                edge *= smoothstep(-0.2, 0.0, x - 1.2 * phase.w);
                float z = y / h;
                float a = edge * 0.94 * exp(-4.4 * z * z);
                float s = (x - 0.5 - phase.z - phase.w * 0.55) / (radius * 1.5) + 0.5;
                float3 rgb = mix(float3(0.99,0.31,0.29), float3(1.0,0.85,0.08), smoothstep(0.25,0.47,s));
                rgb = mix(rgb, float3(0.13,0.79,0.43), smoothstep(0.49,0.67,s));
                rgb = mix(rgb, float3(0.16,0.52,1.0), smoothstep(0.65,0.85,s));
                rgb = mix(float3(tint.rgb), rgb, phase.y);

                float2 grid = float2(p.x, size.y - p.y) / (size.z * float2(2.9, 2.1));
                grid.x += 0.5 * mod(floor(grid.y), 2.0);
                float d = length((fract(grid) - 0.5) * float2(2.9, 2.1)) * size.z;
                float dotMask = 1.0 - smoothstep(0.34 * size.z - 0.5, 0.34 * size.z + 0.5, d);
                float dots = dotMask * a * (0.18 + 0.48 * smoothstep(0.28, 0.8, h));
                return half4(rgb * a * (1.0 - dots) + dots, a + dots * (1.0 - a));
            }
        """
    }
}

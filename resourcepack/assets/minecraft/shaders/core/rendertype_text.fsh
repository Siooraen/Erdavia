#version 330
#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
uniform sampler2D Sampler0;
in float sphericalVertexDistance;
in float cylindricalVertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
in vec2 atlasPoint;
flat in int kind;
out vec4 fragColor;

void main() {
    vec4 raw = texture(Sampler0,texCoord0);
    if (kind == 7 || kind == 8) {
        ivec3 rgb = ivec3(round(raw.rgb * 255.0));
        int ink = (rgb.r << 16) | (rgb.g << 8) | rgb.b;
        bool plate = kind == 7 && (ink == 0xc2a477 || ink == 0x755440 ||
            ink == 0x37303a || ink == 0x48363a || ink == 0xf4d297 || ink == 0xd9ab6c);
        if (!plate && raw.a > 0.1) {
            float d = abs(atlasPoint.x - mix(-1.18, 1.18, atlasPoint.y));
            float light = d < 0.075 ? 0.88 : (d < 0.15 ? 0.47 : (d < 0.225 ? 0.14 : 0.0));
            raw.rgb = mix(raw.rgb, vec3(1.0, 0.98, 0.91), light);
        }
    }
    if (kind == 9 || kind == 10) {
        float w = kind == 9 ? 16.0 : 26.0;
        vec2 p = atlasPoint * vec2(w + 2.0, 6.0) - 1.0;
        float q = vertexColor.r;
        float filled = clamp((q*w - p.x) / max(fwidth(p.x), 0.0001) + 0.5, 0.0, 1.0);
        vec3 low = vec3(255,100,101), mid = vec3(255,207,84), high = vec3(88,232,149);
        vec3 tint = q < 0.5 ? mix(low,mid,q*2.0) : mix(mid,high,2.0*q-1.0);
        bool side = p.x < 0.0 || p.x >= w;
        bool rim = p.y < 0.0 || p.y >= 4.0;
        if (side && rim) discard;
        vec3 c = vec3(12,17,28);
        if (side || rim) {
            if (q <= 0.0) c = p.x < 0.0 ? low : vec3(136,62,74);
            if (q >= 1.0) c = p.x >= w ? vec3(166,255,210) : vec3(34,134,91);
        } else {
            vec3 rail = p.y < 1.0 ? vec3(68,72,89) : (p.y >= 3.0 ? vec3(37,41,54) : vec3(49,54,72));
            vec3 face = p.y < 1.0 ? mix(tint,vec3(255.0),0.38) : (p.y >= 3.0 ? tint*0.66 : tint);
            c = mix(mix(rail,tint,q <= 0.0 ? 0.33 : 0.075), face, filled);
        }
        fragColor = vec4(c / 255.0, vertexColor.a) * ColorModulator;
        return;
    }
    if (kind == 6) {
        // 80 px inside an 84 px glyph. Side bearings and corner markers stay invisible.
        vec2 p = atlasPoint * vec2(84.0, 8.0) - vec2(2.0);
        float dx = max(fwidth(p.x), 0.0001);
        if (p.x < 0.0 || p.x >= 80.0 || p.y < 0.0 || p.y >= 5.0) discard;
        const vec3 rail[5] = vec3[5](
            vec3(86.0,81.0,91.0), vec3(60.0,57.0,67.0), vec3(53.0,51.0,61.0),
            vec3(53.0,51.0,61.0), vec3(39.0,37.0,48.0));
        float q = vertexColor.r;
        float filled = clamp((q * 80.0 - p.x) / dx + 0.5, 0.0, 1.0);
        if (q <= 0.0) filled = 0.0;
        if (q >= 1.0) filled = 1.0;
        fragColor = vec4(mix(rail[int(p.y)] / 255.0, raw.rgb, filled), vertexColor.a) * ColorModulator;
        return;
    }
    if (kind == 5) {
        // Shade only outside the map rectangle, regardless of glyph batch order.
        if (max(abs(atlasPoint.x),abs(atlasPoint.y)) <= 1.0) discard;
        fragColor = vec4(0.025,0.046,0.085,0.88*vertexColor.a);
        return;
    }
    if (kind == 3) {
        fragColor = vec4(raw.rgb,vertexColor.a);
        return;
    }
    if (kind == 4) {
        ivec3 pixel = ivec3(round(raw.rgb*255.0));
        if (raw.a < 0.01 || (pixel.r == 17 && pixel.g == 91 && pixel.b >= 205 && pixel.b <= 208)) discard;
        fragColor = vec4(raw.rgb,raw.a*vertexColor.a);
        return;
    }
    if (kind == 2) {
        float r = length(atlasPoint);
        if (r > 0.966) discard;
        fragColor = vec4(raw.rgb*(1.0-0.23*r*r),vertexColor.a);
        return;
    }
    if (kind == 1) {
        ivec3 pixel = ivec3(round(raw.rgb*255.0));
        if (pixel.r == 17 && pixel.g == 91 && pixel.b >= 201 && pixel.b <= 204) discard;
    }
    vec4 color = raw*vertexColor*ColorModulator;
    if (color.a < 0.1) discard;
    fragColor = apply_fog(color,sphericalVertexDistance,cylindricalVertexDistance,
        FogEnvironmentalStart,FogEnvironmentalEnd,FogRenderDistanceStart,FogRenderDistanceEnd,FogColor);
}

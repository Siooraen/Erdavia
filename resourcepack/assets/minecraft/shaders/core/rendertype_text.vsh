#version 330
#moj_import <minecraft:globals.glsl>
#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
#moj_import <minecraft:sample_lightmap.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
uniform sampler2D Sampler0;
uniform sampler2D Sampler2;
out float sphericalVertexDistance;
out float cylindricalVertexDistance;
out vec4 vertexColor;
out vec2 texCoord0;
out vec2 atlasPoint;
flat out int kind;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position,1.0);
    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
    vertexColor = Color * sample_lightmap(Sampler2, UV2);
    texCoord0 = UV0;
    atlasPoint = vec2(0.0);
    kind = 0;
    ivec3 code = ivec3(round(Color.rgb * 255.0));
    // Match the reserved HudText.raised palette only in orthographic GUI rendering.
    if (ProjMat[3][3] >= 0.5) {
        int tagColor = (code.r << 16) | (code.g << 8) | code.b;
        // Rarity ribbon: align its top with the weapon title, independently of the icon.
        if (tagColor == 0xf7fbfd) {
            gl_Position = ProjMat * ModelViewMat * vec4(Position - vec3(0.0, 6.0, 0.0), 1.0);
            vertexColor = vec4(sample_lightmap(Sampler2, UV2).rgb, Color.a);
            return;
        }
        // BakedSheetGlyph quad order in 26.1.2: TL, BL, BR, TR.
        if (tagColor >= 0xf7fbfa && tagColor <= 0xf7fbfc) {
            int cornerId = gl_VertexID & 3;
            vec2 uv = vec2(cornerId >= 2 ? 1.0 : 0.0, cornerId == 1 || cornerId == 2 ? 1.0 : 0.0);
            float cycle = fract(GameTime * 300.0);
            vertexColor = vec4(sample_lightmap(Sampler2, UV2).rgb, Color.a);
            if (tagColor == 0xf7fbfc) {
                float press = smoothstep(0.55, 0.565, cycle) * (1.0 - smoothstep(0.60, 0.615, cycle));
                gl_Position = ProjMat * ModelViewMat * vec4(Position + vec3(0.0, (1.0 - uv.y) * press, 0.0), 1.0);
            } else if (cycle < 0.20) {
                kind = tagColor == 0xf7fbfa ? 7 : 8;
                atlasPoint = vec2(uv.x - uv.y, cycle * 5.0);
            }
            return;
        }
        // Move 9 px stars from the first Lore row onto the title: 12 px row gap + 1 px title lift - 2 px ascent difference.
        if (tagColor == 0xf7fbf9) {
            gl_Position = ProjMat * ModelViewMat * vec4(Position - vec3(0.0, 11.0, 0.0), 1.0);
            vertexColor = vec4(sample_lightmap(Sampler2, UV2).rgb, Color.a);
            return;
        }
        // Equipment and supply subtitles share the same two-pixel offset.
        if (tagColor == 0xf7f5ed ||
            tagColor == 0x94e897 ||
            tagColor == 0x91cbfd ||
            tagColor == 0xe3a7fd ||
            tagColor == 0xfcda83 ||
            tagColor == 0xfc6467 ||
            tagColor == 0xd2d0cf ||
            tagColor == 0x74d9af ||
            tagColor == 0xfccb72 ||
            tagColor == 0x03aba8 ||
            tagColor == 0xa19ea7 ||
            tagColor == 0xe5e0d1) {
            gl_Position = ProjMat * ModelViewMat * vec4(Position - vec3(0.0, 2.0, 0.0), 1.0);
            vertexColor.rgb = vec3(code ^ ivec3(3,1,2)) / 255.0 * sample_lightmap(Sampler2, UV2).rgb;
            return;
        }
        if (tagColor == 0xfefdfc ||
            tagColor == 0x82ddb3 ||
            tagColor == 0xf2898b ||
            tagColor == 0xa39da6 ||
            tagColor == 0xf5f6ec ||
            tagColor == 0x96eb96 ||
            tagColor == 0x93c8fc ||
            tagColor == 0xe1a4fc ||
            tagColor == 0xfed982 ||
            tagColor == 0xfe6766 ||
            tagColor == 0xd0d3ce ||
            tagColor == 0x76daae ||
            tagColor == 0xfec873 ||
            tagColor == 0x01a8a9) {
            gl_Position = ProjMat * ModelViewMat * vec4(Position - vec3(0.0, 1.0, 0.0), 1.0);
            vertexColor.rgb = vec3(code ^ ivec3(1,2,3)) / 255.0 * sample_lightmap(Sampler2, UV2).rgb;
            return;
        }
    }
    // Dedicated quality glyph: FE 61 pp, pp is the integer percentage.
    if (code.r == 254 && (code.g == 97 || code.g == 98 || (code.g >= 108 && code.g <= 111)) && code.b <= 100 && ProjMat[3][3] >= 0.5) {
        ivec2 sizePx = textureSize(Sampler0, 0);
        ivec2 uvPx = clamp(ivec2(floor(UV0 * vec2(sizePx))), ivec2(0), sizePx - ivec2(1));
        ivec3 tag = ivec3(round(texelFetch(Sampler0, uvPx, 0).rgb * 255.0));
        if (code.g >= 98 && tag.r == 17 && tag.g == 91 && tag.b >= 213 && tag.b <= 220) {
            int edgeId = tag.b - 213;
            kind = edgeId < 4 ? 9 : 10;
            atlasPoint = vec2(edgeId & 1, (edgeId >> 1) & 1);
            if (kind == 10) {
                float lift = code.g == 98 ? 12.0 : float(code.g - 98);
                gl_Position = ProjMat * ModelViewMat * vec4(Position - vec3(0.0, lift, 0.0), 1.0);
            }
            vertexColor = vec4(float(code.b) / 100.0, 0.0, 0.0, Color.a);
        } else if (tag.r == 17 && tag.g == 91 && tag.b >= 209 && tag.b <= 212) {
            kind = 6;
            int edge = tag.b - 209;
            atlasPoint = vec2(edge & 1, edge >> 1);
            vertexColor = vec4(float(code.b) / 100.0, 0.0, 0.0, Color.a);
        }
        return;
    }
    if ((code.r < 248 || code.r > 253) || ProjMat[3][3] < 0.5) return;
    vec2 sheet = vec2(textureSize(Sampler0,0));
    ivec2 at = ivec2(floor(UV0 * sheet));
    ivec3 mark = ivec3(round(texelFetch(Sampler0,at,0).rgb * 255.0));
    int firstCorner = code.r <= 251 ? 205 : 201;
    if (mark.r != 17 || mark.g != 91 || mark.b < firstCorner || mark.b > firstCorner+3) return;
    vertexColor = vec4(1.0,1.0,1.0,Color.a);
    if (code.r == 253) {
        kind = 1;
        gl_Position.xy += vec2(code.g,code.b-128) * vec2(ProjMat[0][0],ProjMat[1][1]);
        return;
    }
    // Recover the corner from the bitmap itself. This survives batching across font pages.
    int corner = mark.b - firstCorner;
    vec2 side = vec2(corner & 1,corner >> 1);
    vec2 unit = abs(vec2(ProjMat[0][0],ProjMat[1][1]));

    bool movingMarker = code.r < 251;
    bool big = movingMarker || code.g >= 128;
    // Fit a 16:9 rectangle into the available screen without stretching the terrain.
    float k = min(0.94/(96.0*unit.x), 0.90/(54.0*unit.y));
    vec2 halfSize = big ? vec2(96.0,54.0)*k : vec2(39.0);
    vec2 centre = big ? vec2(0.0) : vec2(1.0) - 48.0*unit;
    float inset = 216.0/224.0;
    if (code.r <= 251) {
        kind = 4;
        int diameter = code.g & 127;
        int yaw = code.b;
        vec2 local = side * 2.0 - 1.0;
        if (movingMarker) {
            int packedValue = ((code.r-248)*256+code.g)*256+code.b;
            int fields = packedValue / 64;
            diameter = fields / 109 + 4;
            yaw = (packedValue % 64)*4;
            float dx = round((gl_Position.x/unit.x - side.x*8.0)*0.5);
            float dz = float(fields % 109 - 54);
            vec2 limit = max(vec2(0.0),halfSize*vec2(0.93,0.88)-0.5*float(diameter));
            centre = clamp(vec2(dx,-dz)*k*inset,-limit,limit)*unit;
        } else if (big && diameter == 127) {
            kind = 5;
            atlasPoint = local / (halfSize * unit);
            gl_Position.xy = vec2(local.x, -local.y);
            return;
        }
        vec2 scale = big ? halfSize : vec2(42.0);
        if (diameter > 0) {
            // Rotate the north-facing sprite clockwise in GUI pixel space.
            float angle = float(yaw) * 0.0245436926 + 3.14159265;
            float s = sin(angle), c = cos(angle);
            local = mat2(c,s,-s,c) * local;
            scale = vec2(float(diameter)*0.5);
        }
        gl_Position.xy = centre + vec2(local.x,-local.y)*scale*unit;
        gl_Position.z += ProjMat[2][2] * (diameter == 0 ? 0.25 : 0.5);
        return;
    }
    kind = big ? 3 : 2;
    float col = round((gl_Position.x/unit.x + 112.0 - side.x*6.0)/7.0);
    vec2 tile = vec2(col + float(code.b)*32.0, code.g & 127);
    atlasPoint = (tile + side)/(big ? vec2(48.0,27.0) : vec2(16.0)) - 1.0;
    texCoord0 = (vec2(at) + vec2(1.01) - side*1.02)/sheet;
    gl_Position.xy = centre + vec2(atlasPoint.x,-atlasPoint.y)*halfSize*(big ? inset : 1.0)*unit;
}
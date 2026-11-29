#version 150

// The painted skies' fragment shader on 1.21.6 to 1.21.8: vanilla's rendertype_text_background, throwing away only
// pixels with nothing left of them. Vanilla's throws away everything fainter than a tenth, so a painted sky fading in at
// dusk showed nothing until it stood at a tenth and then came in at once (and went out the same way).

#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;

in float sphericalVertexDistance;
in float cylindricalVertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;

out vec4 fragColor;

void main() {
    vec4 color = vertexColor * ColorModulator;
    if (color.a == 0.0) {
        discard;
    }
    fragColor = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}

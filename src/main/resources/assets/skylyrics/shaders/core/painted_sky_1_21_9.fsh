#version 330

// The painted skies' fragment shader on 1.21.9 to 26.2: vanilla's text background one (rendertype_text_background,
// text_background on 26.2), throwing away only pixels with nothing left of them. Vanilla's throws away everything fainter
// than a tenth, so a painted sky fading in at dusk showed nothing until it stood at a tenth and then came in at once (and
// went out the same way). 26.3 draws the painted skies with its debug quads, whose shader already keeps faint pixels.

#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>

in float sphericalVertexDistance;
in float cylindricalVertexDistance;
in vec4 vertexColor;

out vec4 fragColor;

void main() {
    vec4 color = vertexColor * ColorModulator;
    if (color.a == 0.0) {
        discard;
    }
    fragColor = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}

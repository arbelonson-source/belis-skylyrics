#version 150

// The painted skies' fragment shader on 1.21.2 to 1.21.5: vanilla's rendertype_text_background, throwing away only
// pixels with nothing left of them. Vanilla's throws away everything fainter than a tenth, so a painted sky fading in at
// dusk showed nothing until it stood at a tenth and then came in at once (and went out the same way).

#moj_import <minecraft:fog.glsl>

uniform sampler2D Sampler0;

uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;

out vec4 fragColor;

void main() {
    vec4 color = vertexColor * ColorModulator;
    if (color.a == 0.0) {
        discard;
    }
    fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);
}

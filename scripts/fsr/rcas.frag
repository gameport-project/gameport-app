#version 450
precision mediump float;
precision highp int;
// FidelityFX RCAS (robust contrast adaptive sharpening), the sharpening half of FSR 1, after AMD's FidelityFX-FSR.
//
// Copyright (c) 2021 Advanced Micro Devices, Inc. All rights reserved.
// Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without
// restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom
// the Software is furnished to do so, subject to the following conditions: the above copyright notice and this permission notice shall be included in all copies or substantial portions
// of the Software. THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A
// PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT,
// TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
layout(set = 0, binding = 0) uniform sampler2D src;
// centre and halfAxes, in pixels of the image: the ellipse that is sharpened, fading out toward its edge.
layout(push_constant) uniform Push { highp vec2 centre; highp vec2 halfAxes; highp float sharp; highp int gamma; } pc;
layout(location = 0) out vec4 outColor;

vec3 fetch(highp ivec2 p, highp ivec2 hi) {
    vec3 c = texelFetch(src, clamp(p, ivec2(0), hi), 0).rgb;
    // An sRGB image is read as linear light: RCAS works on a perceptual curve, here a square root (much cheaper than the exact one).
    return pc.gamma != 0 ? sqrt(max(c, vec3(0.0))) : c;
}

void main() {
    highp ivec2 p = ivec2(gl_FragCoord.xy);
    highp ivec2 hi = textureSize(src, 0) - ivec2(1);
    vec4 center = texelFetch(src, clamp(p, ivec2(0), hi), 0);
    highp float r = length((gl_FragCoord.xy - pc.centre) / pc.halfAxes);
    float weight = 1.0 - smoothstep(0.7, 1.0, r);
    // Outside the ellipse the pixel is the game's own, without reading its neighbours.
    if (weight <= 0.0) { outColor = center; return; }
    vec3 e = pc.gamma != 0 ? sqrt(max(center.rgb, vec3(0.0))) : center.rgb;
    vec3 b = fetch(p + ivec2(0, -1), hi);
    vec3 d = fetch(p + ivec2(-1, 0), hi);
    vec3 f = fetch(p + ivec2(1, 0), hi);
    vec3 h = fetch(p + ivec2(0, 1), hi);
    highp vec3 mn4 = min(min(b, d), min(f, h));
    highp vec3 mx4 = max(max(b, d), max(f, h));
    highp vec3 hitMin = mn4 / (4.0 * mx4 + 1e-4);
    highp vec3 hitMax = (vec3(1.0) - mx4) / (4.0 * mn4 - vec3(4.0) - 1e-4);
    highp vec3 lobeRGB = max(-hitMin, hitMax);
    float lobe = max(-0.1875, min(max(lobeRGB.r, max(lobeRGB.g, lobeRGB.b)), 0.0)) * pc.sharp * weight;
    vec3 outRGB = (lobe * (b + d + f + h) + e) / (4.0 * lobe + 1.0);
    outRGB = clamp(outRGB, 0.0, 1.0);
    if (pc.gamma != 0) outRGB *= outRGB;
    outColor = vec4(outRGB, center.a);
}

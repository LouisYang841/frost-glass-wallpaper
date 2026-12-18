#version 300 es
precision highp float;
precision highp int;
uniform sampler2D tInput;
uniform vec2 uTexelSize;
uniform float uRadius;
in vec2 vUv;
out vec4 fragColor;

void main() {
  vec2 d = uTexelSize * uRadius;
  vec4 c  = texture(tInput, vUv) * 0.20;
  c += texture(tInput, vUv + vec2( d.x,  0.0)) * 0.115;
  c += texture(tInput, vUv + vec2(-d.x,  0.0)) * 0.115;
  c += texture(tInput, vUv + vec2( 0.0,  d.y)) * 0.115;
  c += texture(tInput, vUv + vec2( 0.0, -d.y)) * 0.115;
  c += texture(tInput, vUv + vec2( d.x,  d.y) * 0.92) * 0.085;
  c += texture(tInput, vUv + vec2(-d.x,  d.y) * 0.92) * 0.085;
  c += texture(tInput, vUv + vec2( d.x, -d.y) * 0.92) * 0.085;
  c += texture(tInput, vUv + vec2(-d.x, -d.y) * 0.92) * 0.085;
  fragColor = c;
}
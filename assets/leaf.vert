#version 300 es
precision highp float;
precision highp int;
layout(location = 0) in vec3 aPosition;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aUv;
layout(location = 3) in vec4 aInstMat0;
layout(location = 4) in vec4 aInstMat1;
layout(location = 5) in vec4 aInstMat2;
layout(location = 6) in vec4 aInstMat3;
layout(location = 7) in vec3 aLeafColor;
layout(location = 8) in vec4 aLeafParams;

uniform mat4 uProjView;
uniform mat4 uModel;
uniform float uTime;
uniform float uWind;

out vec2 vUv;
out vec3 vNormalW;
out vec3 vWorldPos;
out float vRigDepth;
out vec3 vLeafColor;
out vec4 vLeafParams;

void main() {
  mat4 instMat = mat4(aInstMat0, aInstMat1, aInstMat2, aInstMat3);
  vUv = aUv;
  vLeafColor = aLeafColor;
  vLeafParams = aLeafParams;

  float phase = aLeafParams.x;
  float swayAmp = aLeafParams.y * uWind;

  vec4 rigOrigin = instMat * vec4(0.0, 0.0, 0.0, 1.0);
  float gust = sin(uTime * 0.82 + rigOrigin.x * 1.25 + rigOrigin.y * 0.72 + phase) * 0.65
             + sin(uTime * 1.85 + rigOrigin.x * 2.5 - rigOrigin.z * 1.6 + phase * 1.7) * 0.35;
  float flutter = sin(uTime * 3.1 + phase * 3.1 + aPosition.y * 5.0) * 0.20;

  float bend = aUv.y * aUv.y;
  vec3 localPos = aPosition;
  localPos.x += gust * 0.085 * swayAmp * bend;
  localPos.z += (gust * 0.065 + flutter * 0.038) * swayAmp * bend;
  localPos.y += abs(gust) * -0.012 * swayAmp * bend;

  vec4 rigPos = instMat * vec4(localPos, 1.0);
  vRigDepth = max(0.0, -rigPos.z);

  vec4 worldPos = uModel * rigPos;
  vWorldPos = worldPos.xyz;

  mat3 worldRot = mat3(uModel) * mat3(instMat);
  vNormalW = normalize(worldRot * aNormal);

  gl_Position = uProjView * worldPos;
}
#version 300 es
precision highp float;
precision highp int;
layout(location = 0) in vec3 aPosition;
uniform mat4 uProjView;
uniform mat4 uModel;
out vec2 vPlanePos;
out vec3 vWorldPos;
out vec3 vTangentW;
out vec3 vBitangentW;
out vec3 vNormalW;
void main() {
  vPlanePos = aPosition.xy;
  vec4 wp = uModel * vec4(aPosition, 1.0);
  vWorldPos = wp.xyz;
  mat3 rot = mat3(uModel);
  vTangentW   = normalize(rot * vec3(1.0, 0.0, 0.0));
  vBitangentW = normalize(rot * vec3(0.0, 1.0, 0.0));
  vNormalW    = normalize(rot * vec3(0.0, 0.0, 1.0));
  gl_Position = uProjView * wp;
}
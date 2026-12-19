#version 300 es
precision highp float;
precision highp int;

uniform vec3 uLightDir;
uniform vec3 uCameraPos;
uniform vec3 uSunColor;
uniform vec3 uSkyColor;
uniform float uMaxDepth;
uniform float uPhysical;
uniform float uNightMix;

in vec2 vUv;
in vec3 vNormalW;
in vec3 vWorldPos;
in float vRigDepth;
in vec3 vLeafColor;
in vec4 vLeafParams;

out vec4 fragColor;

void main() {
  float cx = abs(vUv.x - 0.5) * 2.0;
  float midrib = exp(-cx * 18.0) * (1.0 - smoothstep(0.05, 1.0, vUv.y));
  float lateralCoord = (vUv.y * 8.5 - cx * 2.4);
  float lateral = pow(0.5 + 0.5 * cos(lateralCoord * 6.28318), 8.0)
                * smoothstep(0.04, 0.16, cx)
                * (1.0 - smoothstep(0.55, 0.95, cx))
                * smoothstep(0.05, 0.25, vUv.y)
                * (1.0 - smoothstep(0.72, 1.0, vUv.y));
  float veins = clamp(midrib * 0.68 + lateral * 0.38, 0.0, 1.0) * vLeafParams.w;

  vec3 N = normalize(vNormalW);
  if (!gl_FrontFacing) N = -N;

  vec3 L = normalize(mix(uLightDir,vec3(-.269,.281,.921),uNightMix));
  vec3 V = normalize(uCameraPos - vWorldPos);

  float ndl = dot(N, L);
  float wrapDiff = clamp((ndl + 0.42) / 1.42, 0.0, 1.0);

  float backLit = pow(clamp(dot(V, -L + N * 0.35), 0.0, 1.0), 2.0);
  float thinness = mix(0.65, 1.25, vUv.y * 0.52 + cx * 0.44);
  float sss = (0.28 + 0.72 * backLit) * vLeafParams.z * thinness;

  vec3 H = normalize(L + V);
  float specAmt = uPhysical > 0.5 ? 0.03 : 0.11;
  float spec = pow(max(dot(N, H), 0.0), 30.0) * specAmt;

  vec3 baseCol = vLeafColor;
  vec3 veinCol = baseCol * vec3(1.26, 1.38, 0.90) + vec3(0.025, 0.04, 0.006);
  vec3 albedo = mix(baseCol, veinCol, veins * 0.72);

  float leftExposure = 1.0 - smoothstep(-1.6, 2.2, vWorldPos.x);
  vec3 ambCol = mix(vec3(0.032, 0.072, 0.036), vec3(0.145, 0.215, 0.125), leftExposure) * uSkyColor;

  vec3 sunCol = uSunColor;
  vec3 sssTint = (uPhysical > 0.5 ? mix(uSunColor,vec3(1.0),uNightMix) : vec3(1.0)) * albedo * vec3(1.42, 1.54, 0.54);

  vec3 specCol = uPhysical > 0.5 ? uSunColor : vec3(0.85, 0.94, 0.76);
  vec3 color = albedo * (ambCol + sunCol * wrapDiff * (0.44 + 0.42 * leftExposure))
             + sssTint * sss * (0.36 + 0.44 * leftExposure)
             + specCol * spec;

  float depthShade = mix(1.08, 0.54, smoothstep(0.22, 2.35, vRigDepth));
  color *= depthShade;

  float depthFog = smoothstep(0.85, 2.75, vRigDepth) * 0.28;
  color = mix(color, vec3(0.045, 0.105, 0.052) * mix(uSkyColor,vec3(1.0),uNightMix), depthFog);

  float optDepth = clamp((vRigDepth - 0.025) / uMaxDepth, 0.0, 1.0);
  fragColor = vec4(color, optDepth);
}
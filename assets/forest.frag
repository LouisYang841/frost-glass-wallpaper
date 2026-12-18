#version 300 es
precision highp float;
precision highp int;
uniform float uTime;
uniform vec3 uBackdropLight;
uniform vec3 uSkyColor;
in vec2 vUv;
out vec4 fragColor;

float hash21(vec2 p) {
  p = fract(p * vec2(123.34, 456.21));
  p += dot(p, p + 45.32);
  return fract(p.x * p.y);
}

float noise(vec2 p) {
  vec2 i = floor(p);
  vec2 f = fract(p);
  f = f * f * (3.0 - 2.0 * f);
  float a = hash21(i);
  float b = hash21(i + vec2(1.0, 0.0));
  float c = hash21(i + vec2(0.0, 1.0));
  float d = hash21(i + vec2(1.0, 1.0));
  return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(vec2 p) {
  float v = 0.0;
  float a = 0.5;
  mat2 rot = mat2(0.8, 0.6, -0.6, 0.8);
  for (int i = 0; i < 4; i++) {
    v += a * noise(p);
    p = rot * p * 2.02;
    a *= 0.5;
  }
  return v;
}

void main() {
  vec2 uv = vUv;
  float n1 = fbm(uv * vec2(3.6, 3.0) + vec2(uTime * 0.004, -uTime * 0.002));
  float n2 = fbm(uv * vec2(7.0, 6.2) + 3.1);

  float rightToLeft = 1.0 - smoothstep(0.08, 0.95, uv.x + (n1 - 0.5) * 0.32);
  float heightLight = smoothstep(0.05, 0.92, uv.y * 0.72 + (1.0 - uv.x) * 0.35);

  vec3 deepForest = vec3(0.004, 0.018, 0.009);
  vec3 midForest  = vec3(0.022, 0.072, 0.026);
  vec3 mossGreen  = vec3(0.078, 0.175, 0.068);
  vec3 mistyGreen = vec3(0.245, 0.335, 0.205);

  vec3 col = mix(deepForest, midForest, smoothstep(0.18, 0.82, n1));
  col = mix(col, mossGreen, smoothstep(0.15, 0.72, rightToLeft) * (0.65 + 0.35 * n2));
  col = mix(col, mistyGreen, smoothstep(0.46, 0.96, rightToLeft * heightLight + (n1 - 0.5) * 0.28));

  float clearing = exp(-length((uv - vec2(0.24, 0.76)) * vec2(1.75, 1.85)) * 2.2);
  col += vec3(0.13, 0.17, 0.085) * clearing * (0.55 + 0.45 * n2);

  float warmBokeh = smoothstep(0.56, 0.82, n2) * smoothstep(0.32, 0.85, uv.x) * (1.0 - smoothstep(0.20, 0.85, uv.y));
  col += vec3(0.085, 0.125, 0.022) * warmBokeh;

  float lowerLeft = (1.0 - smoothstep(0.0, 0.58, uv.x)) * (1.0 - smoothstep(0.0, 0.52, uv.y));
  col = mix(col, vec3(0.095, 0.175, 0.072), lowerLeft * 0.55);

  float topRightDark = smoothstep(0.45, 0.92, uv.x) * smoothstep(0.45, 0.95, uv.y);
  col *= mix(1.0, 0.28, topRightDark);

  col *= uBackdropLight;
  fragColor = vec4(col, 1.0);
}
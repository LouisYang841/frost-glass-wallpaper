#version 300 es
precision highp float;
precision highp int;

uniform sampler2D tScene;
uniform sampler2D tBlur1;
uniform sampler2D tBlur2;
uniform sampler2D tBlur3;
uniform sampler2D tBlur4;
uniform sampler2D tGlassNormal;

uniform vec2 uResolution;
uniform float uAspect;
uniform float uTime;
uniform vec4 uWipe[12];
uniform vec3 uCameraPos;
uniform vec3 uFixedLightPos;

uniform float uFrost;
uniform float uBaseFrost;
uniform float uBumpStrength;
uniform float uPebbleScale;
uniform float uRefract;
uniform float uGlare;
uniform float uLamp;
uniform float uNightMix;
uniform vec3 uSunTint;
uniform vec3 uSkyColor;
uniform float uWireDensity;
uniform float uWireRefract;
uniform float uWireOpacity;
uniform float uRain;
uniform float uCloud;
uniform float uNight;
uniform float uWarm;
uniform float uLight;
uniform float uPhysical;
uniform float uSplit;

// Teaching breakdown & transfer inspection uniforms
// uViewMode:
//   0 = standard full wired frosted glass
//   1 = raw scene vs uniform blur vs depth-aware blur split comparison
//   2 = pebble height / Voronoi smoothness / normal map inspector
//   3 = glare flat vs micro-facet comparison
//   4 = transfer showcase (uTransferKind: 0=liquid glass UI, 1=foggy wipe, 2=water/heat ripples)
uniform float uViewMode;
uniform float uCompareMix;    // 0..1 wipe or blend
uniform float uDepthViewMix;  // 0..1 overlay optical depth heatmap
uniform float uUniformBlurMix;// 0..1 uniform blur vs depth-aware blur
uniform float uPebblePhase;   // 0=voronoi raw, 1=smooth dome, 2=normal map, 3=dual-scale normal, 4=refracted glass
uniform float uChromaBoost;   // 1.0 default, >1 to highlight RGB dispersion
uniform float uFlatNormalMix; // 0=pebbled normal, 1=flat mirror plane
uniform float uTransferKind;  // 0, 1, 2
uniform float uTransferParam; // continuous driver 0..1

in vec2 vPlanePos;
in vec3 vWorldPos;
in vec3 vTangentW;
in vec3 vBitangentW;
in vec3 vNormalW;

out vec4 fragColor;

const float PI = 3.14159265359;
const float GOLDEN_ANGLE = 2.39996322973;

// ACES Filmic (exact Three.js r187 RRTAndODTFit)
vec3 RRTAndODTFit(vec3 v) {
  vec3 a = v * (v + 0.0245786) - 0.000090537;
  vec3 b = v * (0.983729 * v + 0.4329510) + 0.238081;
  return a / b;
}

vec3 ACESFilmic(vec3 color, float exposure) {
  const mat3 ACESInputMat = mat3(
    vec3(0.59719, 0.07600, 0.02840),
    vec3(0.35458, 0.90834, 0.13383),
    vec3(0.04823, 0.01566, 0.83777)
  );
  const mat3 ACESOutputMat = mat3(
    vec3( 1.60475, -0.10208, -0.00327),
    vec3(-0.53108,  1.10813, -0.07276),
    vec3(-0.07367, -0.00605,  1.07602)
  );
  color *= exposure / 0.6;
  color = ACESInputMat * color;
  color = RRTAndODTFit(color);
  color = ACESOutputMat * color;
  return clamp(color, 0.0, 1.0);
}

vec3 linearToSRGB(vec3 c) {
  vec3 lo = c * 12.92;
  vec3 hi = 1.055 * pow(max(c, vec3(0.0)), vec3(1.0 / 2.4)) - 0.055;
  return mix(lo, hi, step(vec3(0.0031308), c));
}

vec4 finishColor(vec3 linearCol) {
  vec3 mapped = ACESFilmic(max(linearCol, vec3(0.0)), 1.08);
  return vec4(linearToSRGB(mapped), 1.0);
}

float hash12(vec2 p) {
  vec3 p3 = fract(vec3(p.xyx) * 0.1031);
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}

vec2 hash22(vec2 p) {
  vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.xx + p3.yz) * p3.zy);
}

// Live smooth Voronoi for breakdown teaching animation (sharp -> smooth dome)
vec2 liveVoronoi(vec2 p, float smoothness) {
  vec2 n = floor(p);
  vec2 f = fract(p);
  float smoothDist = 8.0;
  float f1 = 8.0;
  float f2 = 8.0;
  for (int j = -1; j <= 1; j++) {
    for (int i = -1; i <= 1; i++) {
      vec2 g = vec2(float(i), float(j));
      vec2 o = hash22(n + g);
      vec2 r = g + (0.16 + 0.68 * o) - f;
      float d = length(r);
      if (smoothness > 0.001) {
        float h = clamp(0.5 + 0.5 * (smoothDist - d) / smoothness, 0.0, 1.0);
        smoothDist = mix(smoothDist, d, h) - smoothness * h * (1.0 - h);
      } else {
        smoothDist = min(smoothDist, d);
      }
      if (d < f1) { f2 = f1; f1 = d; }
      else if (d < f2) { f2 = d; }
    }
  }
  float dome = cos(clamp(smoothDist * 1.48, 0.0, 1.0) * 1.5707963);
  return vec2(dome * dome, clamp(f2 - f1, 0.0, 1.0));
}

// Heartfelt Rain System
vec3 N13(float p) {
  vec3 p3 = fract(vec3(p) * vec3(0.1031, 0.11369, 0.13787));
  p3 += dot(p3, p3.yzx + 19.19);
  return fract(vec3((p3.x + p3.y) * p3.z, (p3.x + p3.z) * p3.y, (p3.y + p3.z) * p3.x));
}
float N1(float t) { return fract(sin(t * 12345.564) * 7658.76); }
float Saw(float b, float t) { return smoothstep(0.0, b, t) * (1.0 - smoothstep(b, 1.0, t)); }

float StaticDrops(vec2 uv, float t) {
  uv *= 52.0;
  vec2 id = floor(uv);
  uv = fract(uv) - 0.5;
  vec3 n = N13(id.x * 107.45 + id.y * 3543.654);
  vec2 p = (n.xy - 0.5) * 0.72;
  float d = length(uv - p);
  float fade = Saw(0.025, fract(t + n.z));
  return (1.0 - smoothstep(0.0, 0.28, d)) * fract(n.z * 10.0) * fade;
}

vec2 DropLayer2(vec2 uv, float t) {
  vec2 UV = uv;
  uv.y += t * 0.75;
  vec2 a = vec2(6.0, 1.0);
  vec2 grid = a * 2.0;
  vec2 id = floor(uv * grid);
  float colShift = N1(id.x);
  uv.y += colShift;
  id = floor(uv * grid);
  vec3 n = N13(id.x * 35.2 + id.y * 2376.1);
  vec2 st = fract(uv * grid) - vec2(0.5, 0.0);

  float x = n.x - 0.5;
  float y = UV.y * 20.0;
  float wiggle = sin(y + sin(y));
  x += wiggle * (0.5 - abs(x)) * (n.z - 0.5);
  x *= 0.7;

  float ti = fract(t + n.z);
  y = (Saw(0.85, ti) - 0.5) * 0.9 + 0.5;
  vec2 p = vec2(x, y);

  float d = length((st - p) * a.yx);
  float mainDrop = 1.0 - smoothstep(0.0, 0.36, d);

  float r = sqrt(1.0 - smoothstep(min(y, 0.999), 1.0, st.y));
  float cd = abs(st.x - x);
  float trailOuter = max(0.21 * r, 1e-4);
  float trailInner = min(0.13 * r * r, trailOuter - 1e-5);
  float trail = 1.0 - smoothstep(trailInner, trailOuter, cd);
  float trailFront = smoothstep(-0.02, 0.02, st.y - y);
  trail *= trailFront * r * r;

  float yDrop = fract(UV.y * 10.0) + (st.y - 0.5);
  float dd = length(st - vec2(x, yDrop));
  float droplets = 1.0 - smoothstep(0.0, 0.28, dd);
  float m = mainDrop + droplets * r * trailFront;
  return vec2(m, trail);
}

vec2 DropsField(vec2 uv, float t, float l0, float l1, float l2) {
  float s = StaticDrops(uv, t) * l0;
  vec2 m1 = DropLayer2(uv, t) * l1;
  vec2 m2 = DropLayer2(uv * 1.85, t) * l2;
  float c = smoothstep(0.30, 1.0, s + m1.x + m2.x);
  return vec2(c, max(m1.y * l0, m2.y * l1));
}

vec4 samplePyramid(vec2 uv, float blurLevel) {
  vec2 cUv = clamp(uv, vec2(0.003), vec2(0.997));
  float b = clamp(blurLevel, 0.0, 1.0) * 4.0;
  if (b < 1.0) return mix(texture(tScene, cUv), texture(tBlur1, cUv), smoothstep(0.0, 1.0, b));
  if (b < 2.0) return mix(texture(tBlur1, cUv), texture(tBlur2, cUv), smoothstep(0.0, 1.0, b - 1.0));
  if (b < 3.0) return mix(texture(tBlur2, cUv), texture(tBlur3, cUv), smoothstep(0.0, 1.0, b - 2.0));
  return mix(texture(tBlur3, cUv), texture(tBlur4, cUv), smoothstep(0.0, 1.0, b - 3.0));
}

float D_GGX(float ndh, float roughness) {
  float a = roughness * roughness;
  float a2 = a * a;
  float d = ndh * ndh * (a2 - 1.0) + 1.0;
  return a2 / (PI * d * d + 1e-5);
}
float G_SchlickGGX(float ndv, float roughness) {
  float r = roughness + 1.0;
  float k = (r * r) / 8.0;
  return ndv / (ndv * (1.0 - k) + k + 1e-5);
}
float F_Schlick(float cosTheta, float f0) {
  return f0 + (1.0 - f0) * pow(clamp(1.0 - cosTheta, 0.0, 1.0), 5.0);
}

float sdRoundedBox(vec2 p, vec2 b, float r) {
  vec2 q = abs(p) - b + r;
  return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

float sdSegment(vec2 p, vec2 a, vec2 b) {
  vec2 pa = p - a;
  vec2 ba = b - a;
  float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1e-6), 0.0, 1.0);
  return length(pa - ba * h);
}

// High-contrast vibrant sky + warm blossom bokeh backdrop (true linear RGB for rich ACES saturation)
vec3 liquidGlassBackdrop(vec2 uv, float blurAmt) {
  vec2 p = (uv - 0.5) * vec2(uAspect, 1.0);
  // Deep iOS daytime sapphire/azure sky in linear space
  vec3 skyTop = vec3(0.004, 0.11, 0.78);
  vec3 skyBot = vec3(0.014, 0.24, 0.92);
  vec3 col = mix(skyBot, skyTop, clamp(uv.y * 1.1, 0.0, 1.0));

  // Diagonal tree branch & sunlit warm cream trunk
  float branchD = sdSegment(p, vec2(-0.55, -0.52), vec2(0.45, 0.56));
  float branchMask = 1.0 - smoothstep(0.032, 0.088 + blurAmt * 0.07, branchD);
  vec3 barkCol = mix(vec3(0.11, 0.07, 0.05), vec3(0.58, 0.48, 0.42), smoothstep(-0.04, 0.05, p.x - p.y * 0.6));
  col = mix(col, barkCol, branchMask * 0.92);

  // Vivid crimson/coral red blossom bokeh patches in linear RGB
  float red1 = 1.0 - smoothstep(0.09, 0.26 + blurAmt * 0.09, length((p - vec2(-0.42, -0.24)) * vec2(0.85, 1.35)));
  float red2 = 1.0 - smoothstep(0.07, 0.24 + blurAmt * 0.09, length((p - vec2(0.34, 0.28)) * vec2(0.95, 1.25)));
  float red3 = 1.0 - smoothstep(0.06, 0.20 + blurAmt * 0.08, length((p - vec2(-0.18, 0.42)) * vec2(0.65, 1.45)));
  float red4 = 1.0 - smoothstep(0.05, 0.18 + blurAmt * 0.07, length((p - vec2(0.12, -0.36)) * vec2(1.1, 0.9)));
  col = mix(col, vec3(0.68, 0.012, 0.016), clamp(red1 * 0.95 + red2 * 0.90 + red3 * 0.85, 0.0, 0.96));
  col = mix(col, vec3(0.85, 0.36, 0.28), red4 * 0.48);

  // Subtle sunlit highlight for refraction contrast
  float sun1 = exp(-length(p - vec2(0.02, 0.06)) * 5.2);
  col += vec3(0.16, 0.20, 0.24) * sun1 * (1.0 - blurAmt * 0.3);
  return col;
}

// Composite one thick convex Apple Liquid Glass UI element (pill or circle)
vec3 compositeLiquidGlassItem(vec3 baseCol, vec2 p, float sd, vec2 grad, float rimW, vec3 tint, float glyphMask) {
  float inside = 1.0 - smoothstep(-0.0025, 0.0025, sd);
  if (inside <= 0.0001) {
    float dropShadow = exp(-max(sd, 0.0) * 18.0) * 0.28;
    return baseCol * (1.0 - dropShadow);
  }
  // Normalized inward distance from border (0 at rim, 1 inside flat center)
  float dNorm = clamp(-sd / rimW, 0.0, 1.0);
  // Thick convex meniscus profile: dramatic optical bending near border, crystal-clear center!
  float rimCurve = pow(1.0 - dNorm, 1.65);
  vec2 lensOff = -grad * rimCurve * 0.235;

  // Low blur (0.03..0.09) for optically crisp liquid glass
  float localBlur = mix(0.03, 0.09, rimCurve);
  vec2 screenUv = gl_FragCoord.xy / uResolution;
  vec2 uvScale = vec2(1.0 / uAspect, 1.0);

  // Strong prismatic RGB dispersion right on the curved rim
  float disp = 0.28 * rimCurve;
  vec3 refr;
  refr.r = liquidGlassBackdrop(screenUv + lensOff * (1.0 + disp) * uvScale, localBlur).r;
  refr.g = liquidGlassBackdrop(screenUv + lensOff * uvScale, localBlur).g;
  refr.b = liquidGlassBackdrop(screenUv + lensOff * (1.0 - disp) * uvScale, localBlur).b;

  // Preserve deep vivid refraction saturation with subtle glass body tint
  refr = mix(refr, refr * 0.80 + tint * 0.45, 0.14);
  refr *= (1.06 + 0.22 * pow(1.0 - dNorm, 3.0));

  // Crisp dual-sided diagonal Fresnel specular rim (signature iOS Liquid Glass highlight)
  vec2 lDir1 = normalize(vec2(-0.68, 0.73));
  vec2 lDir2 = normalize(vec2(0.68, -0.73));
  float rimDir = max(dot(grad, lDir1), 0.0) * 0.95 + max(dot(grad, lDir2), 0.0) * 0.65;
  float edgeSheen = pow(1.0 - dNorm, 4.4) * (0.18 + 0.62 * rimDir);
  float crispBorder = (1.0 - smoothstep(0.0, 0.0052, abs(sd))) * (0.45 + 0.55 * rimDir);
  refr += vec3(0.95, 0.98, 1.0) * (edgeSheen * 0.30 + crispBorder * 0.76);

  // Clean translucent white UI glyph inside the liquid glass button
  refr = mix(refr, vec3(0.98, 0.99, 1.0), glyphMask * 0.90);
  return mix(baseCol, refr, inside);
}

float waterWaveHeight(vec2 p, float t) {
  float r1 = length(p - vec2(-1.8, 0.6));
  float r2 = length(p - vec2(1.9, -0.8));
  float w1 = sin(r1 * 3.4 - t * 4.5) * exp(-r1 * 0.28);
  float w2 = sin(r2 * 4.0 - t * 3.8 + 1.4) * exp(-r2 * 0.30);
  return w1 + w2 + sin(p.y * 2.4 - t * 3.2 + sin(p.x * 1.6)) * 0.28;
}

void main() {
  vec2 screenUv = gl_FragCoord.xy / uResolution;

  if (uSplit > 0.5 && screenUv.x < 0.5 && uViewMode < 0.5) {
    vec3 rawCol = texture(tScene, screenUv).rgb;
    float divLine = 1.0 - smoothstep(0.0, 1.5 / uResolution.x, abs(screenUv.x - 0.5));
    rawCol = mix(rawCol, vec3(0.90, 0.96, 0.90), divLine * 0.65);
    fragColor = finishColor(rawCol);
    return;
  }

  // ---- MODE 2: Pebble Voronoi -> smin Dome -> Normal Map Visualizer ----
  if (uViewMode > 1.5 && uViewMode < 2.5) {
    vec2 p = (screenUv - 0.5) * vec2(uAspect, 1.0) * 6.5;
    float smoothK = mix(0.002, 0.34, clamp(uPebblePhase, 0.0, 1.0));
    vec2 vC = liveVoronoi(p, smoothK);
    float eps = 0.035;
    float hR = liveVoronoi(p + vec2(eps, 0.0), smoothK).x;
    float hL = liveVoronoi(p - vec2(eps, 0.0), smoothK).x;
    float hU = liveVoronoi(p + vec2(0.0, eps), smoothK).x;
    float hD = liveVoronoi(p - vec2(0.0, eps), smoothK).x;
    vec3 nSingle = normalize(vec3((hL - hR) * 4.2, (hD - hU) * 4.2, 1.0));

    // Dual-scale rotated normal (chain-rule transpose)
    mat2 rot37 = mat2(0.8, -0.6, 0.6, 0.8);
    mat2 rot37T = mat2(0.8, 0.6, -0.6, 0.8);
    vec2 p2 = rot37 * p * 1.63 + vec2(3.7, 7.1);
    float h2R = liveVoronoi(p2 + vec2(eps, 0.0), 0.32).x;
    float h2L = liveVoronoi(p2 - vec2(eps, 0.0), 0.32).x;
    float h2U = liveVoronoi(p2 + vec2(0.0, eps), 0.32).x;
    float h2D = liveVoronoi(p2 - vec2(0.0, eps), 0.32).x;
    vec2 g2 = rot37T * vec2(h2L - h2R, h2D - h2U) * 3.4;
    vec3 nDual = normalize(vec3(nSingle.xy * 0.78 + g2 * 0.42, 1.0));

    // Voronoi crisp visual (with subtle ridge lines when smoothK is low)
    float ridgeLine = (1.0 - smoothstep(0.0, 0.08, vC.y)) * (1.0 - smoothstep(0.05, 0.7, uPebblePhase));
    vec3 voronoiCol = mix(vec3(0.04, 0.12, 0.16), vec3(0.55, 0.86, 0.78), vC.x)
                    + vec3(0.95, 0.78, 0.45) * ridgeLine * 0.65;

    // Normal map visual (tangent space RGB): single Voronoi -> dual-scale -> baked high-freq Voronoi + Value Noise normal map
    float dualMix = smoothstep(2.0, 2.55, uPebblePhase);
    float bakedMix = smoothstep(2.45, 3.0, uPebblePhase);
    vec2 gCoord = vPlanePos * 0.52;
    float bTile = 3.0 * uPebbleScale;
    vec4 bt1 = texture(tGlassNormal, gCoord * bTile);
    vec4 bt2 = texture(tGlassNormal, (rot37 * gCoord) * (bTile * 1.63) + vec2(0.37, 0.71));
    vec2 bn1 = bt1.xy * 2.0 - 1.0;
    vec2 bn2 = rot37T * (bt2.xy * 2.0 - 1.0);
    vec2 bakedXY = (bn1 * 0.88 + bn2 * 0.34) * 1.35;
    vec3 nBaked = normalize(vec3(bakedXY, 1.0));
    vec3 activeN = normalize(mix(mix(nSingle, nDual, dualMix), nBaked, bakedMix));
    vec3 normalVis = activeN * 0.5 + 0.5;
    float toNormal = smoothstep(1.0, 2.0, uPebblePhase);
    vec3 col = mix(voronoiCol, normalVis, toNormal);

    // Phase 3->4: apply refraction + RGB chromatic dispersion on background with left (before) vs right (after) split comparison
    float toRefract = smoothstep(3.0, 3.35, uPebblePhase);
    if (toRefract > 0.001) {
      float depthVal = clamp(texture(tScene, screenUv).a, 0.0, 1.0);
      float blurLv = clamp((uBaseFrost * 0.04 + pow(depthVal, 0.72) * 1.15) * uFrost, 0.0, 1.0);
      vec3 plainBlur = samplePyramid(screenUv, blurLv).rgb;

      vec2 refractOff = activeN.xy * 0.044 * vec2(1.0 / uAspect, 1.0) * toRefract;
      float chroma = 0.14 * uChromaBoost * toRefract;
      vec3 refr;
      refr.r = samplePyramid(screenUv + refractOff * (1.0 + chroma), blurLv).r;
      refr.g = samplePyramid(screenUv + refractOff, blurLv).g;
      refr.b = samplePyramid(screenUv + refractOff * (1.0 - chroma), blurLv).b;

      // Subtle pebble relief caustics matching viewMode=0 so 3:29 -> 3:30 micro-surface transition is seamless!
      float pHeight = bt1.b * 0.65 + bt2.b * 0.35;
      float pCurv = (bt1.a - 0.5) * 0.72 + (bt2.a - 0.5) * 0.38;
      float relief = clamp((1.0 + pCurv * 0.28 * uBumpStrength + (pHeight - 0.5) * 0.14 * uBumpStrength), 0.78, 1.24);
      refr *= mix(1.0, relief, toRefract);

      float splitSide = smoothstep(uCompareMix - 0.004, uCompareMix + 0.004, screenUv.x);
      vec3 comparedLin = mix(plainBlur, refr, splitSide);
      vec3 comparedMapped = linearToSRGB(ACESFilmic(comparedLin, 1.08));
      col = mix(col, comparedMapped, toRefract);

      // Clean mint divider line when before/after split is active
      float splitActive = step(0.02, uCompareMix) * step(uCompareMix, 0.98) * toRefract;
      float line = (1.0 - smoothstep(0.0, 2.2 / uResolution.x, abs(screenUv.x - uCompareMix))) * splitActive;
      col = mix(col, vec3(0.50, 0.86, 0.68), line * 0.88);
    }
    fragColor = vec4(col, 1.0);
    return;
  }

  // ---- MODE 4: Transfer Showcase (Liquid Glass UI / Foggy Finger Wipe / Water Ripples) ----
  if (uViewMode > 3.5) {
    vec2 aspectUv = (screenUv - 0.5) * vec2(uAspect, 1.0);
    if (uTransferKind < 0.5) {
      // Case 1: Apple Liquid Glass UI (clear center + strong convex rim bending + RGB edge dispersion)
      vec3 bg = liquidGlassBackdrop(screenUv, 0.22);
      vec2 drift = vec2(sin(uTime * 0.85) * 0.14, cos(uTime * 0.65) * 0.06);
      float eps = 0.003;

      // 1) Center Pill Capsule (Focus style)
      vec2 pPill = aspectUv - drift;
      vec2 pillHalf = vec2(0.34, 0.125);
      float pillR = 0.125;
      float sdPill = sdRoundedBox(pPill, pillHalf, pillR);
      vec2 gPill = normalize(vec2(
        sdRoundedBox(pPill + vec2(eps, 0.0), pillHalf, pillR) - sdRoundedBox(pPill - vec2(eps, 0.0), pillHalf, pillR),
        sdRoundedBox(pPill + vec2(0.0, eps), pillHalf, pillR) - sdRoundedBox(pPill - vec2(0.0, eps), pillHalf, pillR)
      ) + 1e-5);
      // Crescent moon glyph inside left side of pill
      vec2 mp = pPill - vec2(-0.185, 0.0);
      float moon = (1.0 - smoothstep(0.044, 0.048, length(mp))) * smoothstep(0.036, 0.041, length(mp - vec2(0.020, 0.012)));
      float pillBar = 1.0 - smoothstep(-0.002, 0.002, sdRoundedBox(pPill - vec2(0.065, 0.0), vec2(0.115, 0.016), 0.014));
      float pillGlyph = max(moon, pillBar * 0.72);
      vec3 col = compositeLiquidGlassItem(bg, pPill, sdPill, gPill, 0.072, vec3(0.12, 0.20, 0.30), pillGlyph);

      // 2) Upper-left circular Liquid Glass button
      vec2 pTopL = aspectUv - (drift * 0.85 + vec2(-0.16, 0.275));
      float rBtn = 0.112;
      float sdTopL = length(pTopL) - rBtn;
      vec2 gTopL = normalize(pTopL + 1e-5);
      float ringGlyph = (1.0 - smoothstep(0.045, 0.049, length(pTopL))) * smoothstep(0.033, 0.037, length(pTopL));
      col = compositeLiquidGlassItem(col, pTopL, sdTopL, gTopL, 0.058, vec3(0.06, 0.24, 0.45), ringGlyph);

      // 3) Upper-right circular Liquid Glass button
      vec2 pTopR = aspectUv - (drift * 0.85 + vec2(0.16, 0.275));
      float sdTopR = length(pTopR) - rBtn;
      vec2 gTopR = normalize(pTopR + 1e-5);
      float sq1 = (1.0 - smoothstep(-0.002, 0.002, abs(sdRoundedBox(pTopR - vec2(0.012, -0.008), vec2(0.038, 0.028), 0.008)) - 0.005));
      float sq2 = (1.0 - smoothstep(-0.002, 0.002, abs(sdRoundedBox(pTopR - vec2(-0.014, 0.012), vec2(0.034, 0.025), 0.008)) - 0.004)) * 0.55;
      col = compositeLiquidGlassItem(col, pTopR, sdTopR, gTopR, 0.058, vec3(0.12, 0.18, 0.36), max(sq1, sq2));

      // 4) Lower-left circular Liquid Glass button (Bell silhouette)
      vec2 pBotL = aspectUv - (drift * 0.90 + vec2(-0.16, -0.275));
      float sdBotL = length(pBotL) - rBtn;
      vec2 gBotL = normalize(pBotL + 1e-5);
      float bellBody = 1.0 - smoothstep(-0.002, 0.002, sdRoundedBox(pBotL - vec2(0.0, 0.008), vec2(0.028, 0.032), 0.022));
      float bellBase = 1.0 - smoothstep(-0.002, 0.002, sdRoundedBox(pBotL - vec2(0.0, -0.022), vec2(0.038, 0.009), 0.007));
      float bellClap = 1.0 - smoothstep(0.009, 0.012, length(pBotL - vec2(0.0, -0.036)));
      float bellGlyph = max(max(bellBody, bellBase), bellClap);
      col = compositeLiquidGlassItem(col, pBotL, sdBotL, gBotL, 0.058, vec3(0.22, 0.18, 0.16), bellGlyph * 0.92);

      // 5) Lower-right circular Liquid Glass button (Stage Manager / Layout grid glyph)
      vec2 pBotR = aspectUv - (drift * 0.90 + vec2(0.16, -0.275));
      float sdBotR = length(pBotR) - rBtn;
      vec2 gBotR = normalize(pBotR + 1e-5);
      float gTile1 = 1.0 - smoothstep(-0.002, 0.002, abs(sdRoundedBox(pBotR - vec2(-0.022,  0.016), vec2(0.020, 0.014), 0.005)) - 0.004);
      float gTile2 = 1.0 - smoothstep(-0.002, 0.002, abs(sdRoundedBox(pBotR - vec2(-0.022, -0.018), vec2(0.020, 0.014), 0.005)) - 0.004);
      float gTile3 = 1.0 - smoothstep(-0.002, 0.002, abs(sdRoundedBox(pBotR - vec2( 0.024,  0.000), vec2(0.016, 0.030), 0.006)) - 0.004);
      float gridGlyph = max(max(gTile1, gTile2), gTile3);
      col = compositeLiquidGlassItem(col, pBotR, sdBotR, gBotR, 0.058, vec3(0.06, 0.24, 0.48), gridGlyph * 0.92);

      fragColor = finishColor(col);
      return;
    } else if (uTransferKind < 1.5) {
      // Case 2: Realistic Continuous Zig-Zag Finger Wipe (DataTexture-style smooth swept stroke, NO dots, NO white halo!)
      vec2 pts[6];
      pts[0] = vec2(-0.56, -0.24);
      pts[1] = vec2(-0.24,  0.22);
      pts[2] = vec2( 0.00, -0.18);
      pts[3] = vec2( 0.28,  0.24);
      pts[4] = vec2( 0.52, -0.10);
      pts[5] = vec2( 0.64,  0.14);

      float segTotal = clamp(uTransferParam, 0.0, 1.0) * 5.0;
      float minDist = 10.0;
      for (int i = 0; i < 5; i++) {
        float segT = clamp(segTotal - float(i), 0.0, 1.0);
        if (segT <= 0.001) break;
        vec2 a = pts[i];
        vec2 b = mix(pts[i], pts[i + 1], segT);
        minDist = min(minDist, sdSegment(aspectUv, a, b));
      }

      // Organic micro-rough edge breakup (like real condensation wiped by finger, NO bright white feathering!)
      float edgeNoise = (texture(tGlassNormal, screenUv * 5.5).b - 0.5) * 0.022
                      + (texture(tGlassNormal, screenUv * 13.0).b - 0.5) * 0.010;
      float strokeRad = 0.125 + edgeNoise;
      float clearMask = 1.0 - smoothstep(strokeRad - 0.024, strokeRad + 0.012, minDist);

      // Unwiped foggy condensation + fine droplets (completely cleared inside finger track!)
      vec2 fogN = (texture(tGlassNormal, screenUv * 4.2).xy * 2.0 - 1.0) * 0.010 * (1.0 - clearMask);
      float dropMask = 0.0;
      vec2 dropGrad = vec2(0.0);
      if (clearMask < 0.99) {
        float rt = uTime * 0.10;
        vec2 rUv = aspectUv * 1.45;
        vec2 df = DropsField(rUv, rt, 1.6, 0.55, 0.55);
        vec2 e = vec2(0.0012, 0.0);
        float dx = DropsField(rUv + e.xy, rt, 1.6, 0.55, 0.55).x;
        float dy = DropsField(rUv + e.yx, rt, 1.6, 0.55, 0.55).x;
        dropMask = df.x * (1.0 - clearMask);
        dropGrad = vec2(dx - df.x, dy - df.x) * (1.0 - clearMask);
      }

      vec3 sharpBg = texture(tScene, clamp(screenUv, vec2(0.003), vec2(0.997))).rgb;
      vec3 foggyBg = samplePyramid(screenUv + fogN + dropGrad * 0.16, 0.86 * (1.0 - dropMask * 0.55)).rgb;
      // Realistic cool condensation tint on unwiped glass (zero bright white edge halo)
      foggyBg = mix(foggyBg, foggyBg * vec3(0.84, 0.90, 0.96) + vec3(0.045, 0.058, 0.072), 0.56);
      foggyBg += vec3(0.28, 0.34, 0.38) * pow(clamp(length(dropGrad) * 14.0, 0.0, 1.0), 2.0) * dropMask * 0.45;

      vec3 col = mix(foggyBg, sharpBg, clearMask);
      fragColor = finishColor(col);
      return;
    } else {
      // Case 3: Dynamic Water Ripples & Heat Wave Normal Refraction (subtle natural specular, no fake white glare!)
      vec2 p = aspectUv * 10.0;
      float eps = 0.03;
      float hC = waterWaveHeight(p, uTime);
      float hR = waterWaveHeight(p + vec2(eps, 0.0), uTime);
      float hL = waterWaveHeight(p - vec2(eps, 0.0), uTime);
      float hU = waterWaveHeight(p + vec2(0.0, eps), uTime);
      float hD = waterWaveHeight(p - vec2(0.0, eps), uTime);
      float gx = (hR - hL) / (2.0 * eps);
      float gy = (hU - hD) / (2.0 * eps);
      float lap = (hR + hL + hU + hD - 4.0 * hC) / (eps * eps);

      vec2 grad = vec2(gx, gy) * 0.42;
      vec2 off = clamp(grad * 0.046, vec2(-0.08), vec2(0.08));
      vec3 col;
      col.r = samplePyramid(screenUv + off * 1.12, 0.06).r;
      col.g = samplePyramid(screenUv + off,        0.06).g;
      col.b = samplePyramid(screenUv + off * 0.88, 0.06).b;
      // Subtle optical caustic convergence + restrained sharp specular highlight
      col *= (1.0 + clamp(-lap * 0.012, -0.09, 0.14));
      vec3 N = normalize(vec3(grad * 1.25, 1.0));
      vec3 H = normalize(normalize(vec3(-0.4, 0.6, 1.0)) + vec3(0.0, 0.0, 1.0));
      float sparkle = pow(max(dot(N, H), 0.0), 96.0) * 0.16;
      col += vec3(0.82, 0.94, 0.88) * sparkle;
      fragColor = finishColor(col);
      return;
    }
  }

  // ---- STANDARD & BREAKDOWN MODES (0, 1, 3) ----
  vec2 glassCoord = vPlanePos * 0.52;
  float baseTile = 3.0 * uPebbleScale;
  vec2 pUv1 = glassCoord * baseTile;
  mat2 rot37 = mat2(0.8, -0.6, 0.6, 0.8);
  mat2 rot37T = mat2(0.8, 0.6, -0.6, 0.8);
  vec2 pUv2 = (rot37 * glassCoord) * (baseTile * 1.63) + vec2(0.37, 0.71);

  vec4 tex1 = texture(tGlassNormal, pUv1);
  vec4 tex2 = texture(tGlassNormal, pUv2);

  vec2 n1 = tex1.xy * 2.0 - 1.0;
  vec2 n2 = rot37T * (tex2.xy * 2.0 - 1.0);

  vec2 combinedN = (n1 * 0.78 + n2 * 0.42) * uBumpStrength * (1.0 - uFlatNormalMix);
  vec2 refractN  = (n1 * 0.88 + n2 * 0.34) * uBumpStrength * (1.0 - uFlatNormalMix);

  float pebbleHeight = tex1.b * 0.65 + tex2.b * 0.35;
  float pebbleCurv   = (tex1.a - 0.5) * 0.72 + (tex2.a - 0.5) * 0.38;

  float wipe = 0.0;
  for (int i=0; i<12; ++i) {
    vec4 mark=uWipe[i];
    float d=length((screenUv-mark.xy)*vec2(uAspect,1.0));
    wipe=max(wipe,mark.z*(1.0-smoothstep(0.018,0.090,d)));
  }
  float wetness = uRain * (1.0-wipe);
  float rainDropMask = 0.0;
  float rainTrailMask = 0.0;
  float rainClear = 0.0;
  vec2 rainGrad = vec2(0.0);
  if (wetness > 0.001) {
    float rt = uTime * 0.20;
    vec2 rUv = glassCoord * 2.05;
    vec2 c = DropsField(rUv, rt, 1.9, 1.0, 1.0);
    vec2 e = vec2(0.0009, 0.0);
    float cx = DropsField(rUv + e.xy, rt, 1.9, 1.0, 1.0).x;
    float cy = DropsField(rUv + e.yx, rt, 1.9, 1.0, 1.0).x;
    rainGrad = vec2(cx - c.x, cy - c.x);

    rainDropMask = clamp(c.x * wetness, 0.0, 1.0);
    rainTrailMask = clamp(c.y * wetness, 0.0, 1.0);
    rainClear = clamp(max(rainDropMask * 0.95, rainTrailMask * 0.84), 0.0, 1.0);

    vec2 waterLensN = clamp(rainGrad * 8.5, vec2(-1.2), vec2(1.2));
    combinedN = mix(combinedN, waterLensN, rainDropMask * 0.88);
    refractN  = mix(refractN,  waterLensN * 1.45, rainDropMask * 0.92);
  }


  rainClear=max(rainClear,wipe);
  combinedN*=1.0-0.88*wipe;
  refractN*=1.0-0.92*wipe;
  vec3 T = normalize(vTangentW);
  vec3 B = normalize(vBitangentW);
  vec3 Np = normalize(vNormalW);
  vec3 nLocal = normalize(vec3(combinedN * 1.28, 1.0));
  vec3 N_world = normalize(T * nLocal.x + B * nLocal.y + Np * nLocal.z);

  vec2 refractBase = refractN * uRefract * vec2(1.0 / uAspect, 1.0);
  vec2 rainUvOffset = rainGrad * wetness * 0.22 * vec2(1.0 / uAspect, 1.0);
  vec2 probeUv = clamp(screenUv + refractBase * 0.55 + rainUvOffset * 0.5, vec2(0.003), vec2(0.997));

  float dSharp = texture(tScene, probeUv).a;
  float dBlur1 = texture(tBlur1, probeUv).a;
  float dBlur2 = texture(tBlur2, probeUv).a;

  vec2 px = 2.0 / uResolution;
  float dNear = min(
    min(texture(tScene, clamp(probeUv + vec2(px.x, 0.0), 0.003, 0.997)).a,
        texture(tScene, clamp(probeUv - vec2(px.x, 0.0), 0.003, 0.997)).a),
    min(texture(tScene, clamp(probeUv + vec2(0.0, px.y), 0.003, 0.997)).a,
        texture(tScene, clamp(probeUv - vec2(0.0, px.y), 0.003, 0.997)).a)
  );
  float closeMask = 1.0 - smoothstep(0.04, 0.20, min(dSharp, dNear));
  float midDepth = mix(dBlur1, dBlur2, 0.42);
  float opticalDepth = mix(max(dSharp, midDepth * 0.86), min(dSharp, dNear) * 0.35, closeMask);

  // ---- MODE 1: Depth Blur Breakdown Comparison ----
  if (uViewMode > 0.5 && uViewMode < 1.5) {
    vec3 sharpCol = texture(tScene, screenUv).rgb;
    vec3 flatBlurCol = samplePyramid(screenUv, 0.68).rgb;
    float depthFrost = clamp(pow(opticalDepth, 0.72) * 1.15 * uFrost, 0.0, 1.0);
    vec3 depthBlurCol = samplePyramid(screenUv, depthFrost).rgb;

    // uCompareMix sweeps left-to-right split line; uUniformBlurMix controls left side
    vec3 leftCol = mix(sharpCol, flatBlurCol, uUniformBlurMix);
    vec3 rightCol = depthBlurCol;
    float splitSide = step(uCompareMix, screenUv.x);
    vec3 outCol = mix(leftCol, rightCol, splitSide);

    if (uDepthViewMix > 0.001) {
      vec3 depthHeat = mix(vec3(0.08, 0.78, 0.62), vec3(0.06, 0.14, 0.36), clamp(opticalDepth, 0.0, 1.0));
      outCol = mix(outCol, depthHeat * 0.85, uDepthViewMix * 0.88);
    }
    float line = (1.0 - smoothstep(0.0, 2.2 / uResolution.x, abs(screenUv.x - uCompareMix)))
               * step(0.01, uCompareMix) * step(uCompareMix, 0.99);
    outCol = mix(outCol, vec3(0.50, 0.86, 0.68), line * 0.85);
    fragColor = finishColor(outCol);
    return;
  }

  float effectiveFrost = clamp((uBaseFrost * 0.04 + pow(opticalDepth, 0.72) * 1.15) * uFrost, 0.0, 1.0);
  effectiveFrost *= (1.0 - rainClear * 0.90);

  vec2 refractOffset = refractBase * (0.72 + 0.62 * effectiveFrost) + rainUvOffset;
  float chromaSpread = 0.055 * uChromaBoost;
  vec2 uvR = screenUv + refractOffset * (1.0 + chromaSpread);
  vec2 uvG = screenUv + refractOffset;
  vec2 uvB = screenUv + refractOffset * (1.0 - chromaSpread);

  float diskRadius = (0.0010 + 0.0115 * effectiveFrost) * (0.45 + 0.55 * uFrost) * (1.0 - rainClear * 0.86);
  float rotJitter = hash12(gl_FragCoord.xy) * 6.2831853;

  vec3 transAcc = vec3(0.0);
  for (int i = 0; i < 8; i++) {
    float fi = float(i) + 0.5;
    float r = sqrt(fi / 8.0) * diskRadius;
    float ang = fi * GOLDEN_ANGLE + rotJitter;
    vec2 off = vec2(cos(ang), sin(ang)) * r * vec2(1.0 / uAspect, 1.0);
    vec3 s;
    s.r = samplePyramid(uvR + off, effectiveFrost).r;
    s.g = samplePyramid(uvG + off, effectiveFrost).g;
    s.b = samplePyramid(uvB + off, effectiveFrost).b;
    transAcc += s;
  }
  vec3 transmitted = transAcc * 0.125;

  vec3 wideScatter = texture(tBlur4, clamp(uvG, 0.003, 0.997)).rgb;
  transmitted += wideScatter * (0.075 * uFrost) * (1.0 - rainClear * 0.80);

  float pebbleReliefAmt = uBumpStrength * (1.0 - uFlatNormalMix) * (1.0 - rainDropMask * 0.82);
  float slopeMag = length(combinedN);
  float slopeTrans = 1.0 - clamp(slopeMag * 0.24 * pebbleReliefAmt, 0.0, 0.24);
  float lensCaustic = 1.0 + pebbleCurv * 0.28 * pebbleReliefAmt + (pebbleHeight - 0.5) * 0.14 * pebbleReliefAmt;
  float backRefractBevel = 1.0 + dot(refractN, vec2(-0.55, 0.55)) * 0.16 * pebbleReliefAmt;
  transmitted *= clamp(slopeTrans * lensCaustic * backRefractBevel, 0.68, 1.38);
  transmitted *= (1.0 + rainDropMask * 0.12 + rainTrailMask * 0.04);

  vec3 glassTint = mix(vec3(1.0), vec3(0.92, 0.99, 0.94), 0.42);
  transmitted *= glassTint;

  // Distant sunlight in weather mode, local light in tutorial mode.
  vec3 V = normalize(uCameraPos - vWorldPos);
  vec3 L = normalize(uFixedLightPos - (uPhysical > 0.5 ? vec3(0.0) : vWorldPos));
  if (uNightMix > 0.0) L = normalize(mix(L,normalize(vec3(-.92,.96,3.15)-vWorldPos),uNightMix));
  float lampScale=sqrt(uLamp/0.45);
  float glare=uGlare+0.0147*uNightMix*lampScale;
  vec3 H = normalize(L + V);

  float planeAlign = max(dot(Np, H), 0.0);
  float litMask = smoothstep(0.84, 0.992, planeAlign);

  // Embedded Square Wire Mesh
  if (uWireOpacity > 0.001) {
    vec2 wireSpace = glassCoord * uWireDensity + refractN * uWireRefract * uWireDensity * 0.024;
    vec2 cellDist = abs(fract(wireSpace - 0.5) - 0.5);
    vec2 fw = max(fwidth(wireSpace), vec2(0.001));

    float wireHalfW = 0.025;
    vec2 coreXY = 1.0 - smoothstep(wireHalfW - fw * 0.75, wireHalfW + fw * 1.05, cellDist);
    float wireCore = max(coreXY.x, coreXY.y);
    float wireNode = coreXY.x * coreXY.y;

    float haloHalfW = 0.072;
    vec2 haloXY = 1.0 - smoothstep(haloHalfW - fw * 1.3, haloHalfW + fw * 1.8, cellDist);
    float wireHalo = max(haloXY.x, haloXY.y);

    transmitted *= (1.0 - (wireCore * 0.36 + wireHalo * 0.065) * uWireOpacity);

    float wireSpec = (uPhysical > 0.5 ? min(1.0,uGlare*4.0+uNightMix*lampScale) : 1.0) * pow(max(dot(N_world, H), 0.0), 18.0) * (0.25 + 0.55 * litMask);
    vec3 wireBase = vec3(0.062, 0.092, 0.072) + wideScatter * 0.20;
    vec3 wireHighlight = vec3(0.56, 0.64, 0.58) * wireSpec;
    vec3 wireColor = (wireBase + wireHighlight) * (0.92 + 0.28 * wireNode);

    transmitted = mix(transmitted, transmitted * 0.72 + wireColor, wireCore * 0.90 * uWireOpacity);
  }

  // Dual-Lobe GGX Specular Reflection
  float ndv = max(dot(N_world, V), 0.001);
  float ndl = max(dot(N_world, L), 0.0);
  float ndh = max(dot(N_world, H), 0.0);
  float vdh = max(dot(V, H), 0.0);
  float fresnel = F_Schlick(vdh, 0.045);

  float broadRough = mix(0.245, 0.130, rainClear * 0.7);
  float D_broad = D_GGX(ndh, broadRough);
  float G_broad = G_SchlickGGX(ndv, broadRough) * G_SchlickGGX(ndl, broadRough);
  float specBroad = (D_broad * G_broad) / (4.0 * ndv * ndl + 0.08) * ndl;

  float crispRough = mix(0.132, 0.062, rainClear * 0.8);
  float D_crisp = D_GGX(ndh, crispRough);
  float G_crisp = G_SchlickGGX(ndv, crispRough) * G_SchlickGGX(ndl, crispRough);
  float specCrisp = (D_crisp * G_crisp) / (4.0 * ndv * ndl + 0.06) * ndl;

  float grazingEdge = pow(clamp(1.0 - max(dot(N_world, V), 0.0), 0.0, 1.0), 3.6);
  vec3 rimGlint = vec3(0.042, 0.068, 0.050) * grazingEdge * uBumpStrength * (1.0 - uFlatNormalMix);

  vec3 glareTint = mix(uSunTint,vec3(.865,.905,1.0),uNightMix);
  vec3 specular = glareTint * glare * (
      specBroad * (0.14 + 0.96 * litMask) * (0.55 + 3.2 * fresnel)
    + specCrisp * (0.04 + 0.34 * litMask) * (0.85 + 4.2 * fresnel)
  ) + rimGlint;

  if (rainDropMask > 0.01) {
    vec3 waterN = normalize(T * clamp(rainGrad.x * 8.5, -0.85, 0.85) + B * clamp(rainGrad.y * 8.5, -0.85, 0.85) + Np);
    float dropSpec = pow(max(dot(waterN, H), 0.0), 76.0) * 0.55;
    float dropRim = smoothstep(0.008, 0.055, length(rainGrad)) * (0.03 + 0.08 * clamp(-rainGrad.y * 14.0, 0.0, 1.0));
    specular += (uPhysical > 0.5 ? min(1.0,uGlare*5.0+uNightMix*lampScale) : 1.0) * glareTint * (dropSpec + dropRim) * rainDropMask;
  }

  float coreVeil = pow(litMask, 2.6) * glare * (0.035 + 0.045 * uFrost) * (1.0 - rainClear * 0.72);
  vec3 finalColor = transmitted * (1.0 - clamp(coreVeil * 0.20, 0.0, 0.20))
                  + specular
                  + vec3(0.84, 0.90, 0.84) * coreVeil;

  if (uPhysical > 0.5) {
    // Leaf and background passes already include the sky spectrum.
    float skyLum=max(dot(uSkyColor,vec3(.2126,.7152,.0722)),.001);
    vec3 classic=finalColor*mix(vec3(1.0),uSkyColor/skyLum,.55);
    finalColor=mix(finalColor+.036*uSkyColor*(.80+rainDropMask),classic,uNightMix);
  } else {
    finalColor = mix(finalColor, finalColor*vec3(0.48,0.61,0.79)+vec3(0.008,0.015,0.025), uCloud);
    finalColor = mix(finalColor,finalColor*vec3(.12,.22,.46)+vec3(.003,.008,.024),uNight);
    finalColor = mix(finalColor,finalColor*vec3(1.38,.88,.46)+vec3(.16,.06,0.0),uWarm);
    finalColor *= mix(0.70,1.0,uLight);
  }
  // A soft, cool reflection on the pane independent of the solar beam.
  if (uPhysical < 0.5 && uLamp > 0.001) {
    vec3 lampL = normalize(vec3(-0.92,0.96,3.15)-vWorldPos);
    vec3 lampH = normalize(lampL+V);
    float halo = pow(max(dot(Np,lampH),0.0),52.0);
    float glint = pow(max(dot(N_world,lampH),0.0),185.0);
    vec3 water = normalize(Np + 6.0*(T*rainGrad.x+B*rainGrad.y));
    float drop = rainDropMask*pow(max(dot(water,lampH),0.0),85.0);
    finalColor += uLamp*vec3(0.56,0.77,1.0)*(0.16*halo+0.38*glint+0.57*drop);
  }
  float vig = 1.0 - smoothstep(0.36, 1.42, length(screenUv - 0.5));
  finalColor *= mix(0.84, 1.0, vig);

  fragColor = finishColor(finalColor);
}
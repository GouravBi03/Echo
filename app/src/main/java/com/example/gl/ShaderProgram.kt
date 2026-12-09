package com.example.gl

import android.opengl.GLES30
import android.util.Log

class ShaderProgram(vertexSource: String, fragmentSource: String) {
  val programId: Int

  init {
    val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertexSource)
    val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragmentSource)
    programId = GLES30.glCreateProgram()
    GLES30.glAttachShader(programId, vs)
    GLES30.glAttachShader(programId, fs)
    GLES30.glLinkProgram(programId)

    val linkStatus = IntArray(1)
    GLES30.glGetProgramiv(programId, GLES30.GL_LINK_STATUS, linkStatus, 0)
    if (linkStatus[0] == 0) {
      Log.e(TAG, "Program link failed: ${GLES30.glGetProgramInfoLog(programId)}")
      GLES30.glDeleteProgram(programId)
    }

    GLES30.glDeleteShader(vs)
    GLES30.glDeleteShader(fs)
  }

  fun use() {
    GLES30.glUseProgram(programId)
  }

  fun uniformLocation(name: String): Int = GLES30.glGetUniformLocation(programId, name)

  private fun compileShader(type: Int, source: String): Int {
    val shader = GLES30.glCreateShader(type)
    GLES30.glShaderSource(shader, source)
    GLES30.glCompileShader(shader)
    val status = IntArray(1)
    GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
    if (status[0] == 0) {
      Log.e(TAG, "Shader compile failed ($type): ${GLES30.glGetShaderInfoLog(shader)}")
    }
    return shader
  }

  companion object {
    private const val TAG = "EchoShader"

    const val SHADOW_VERTEX_SHADER = """#version 300 es
layout(location = 0) in vec3 aPos;
uniform mat4 uLightMVP;
void main() {
    gl_Position = uLightMVP * vec4(aPos, 1.0);
}
"""

    const val SHADOW_FRAGMENT_SHADER = """#version 300 es
precision mediump float;
void main() {}
"""

    /**
     * Supports per-vertex color (loc 3) and material type (loc 4):
     * matType 0 = stone/props/character, 1 = animated caustic water, 2 = emissive neon/torch/crystal, 3 = masonry wall
     */
    const val MAIN_VERTEX_SHADER = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aUv;
layout(location = 3) in vec3 aColor;
layout(location = 4) in float aMatType;

uniform mat4 uModel;
uniform mat3 uNormalMat;
uniform mat4 uVP;
uniform mat4 uLightSpace;

out vec3 vWorldPos;
out vec3 vNormal;
out vec2 vUv;
out vec3 vColor;
out float vMatType;
out vec4 vLightSpacePos;

void main() {
    vec4 world = uModel * vec4(aPos, 1.0);
    vWorldPos = world.xyz;
    vNormal = normalize(uNormalMat * aNormal);
    vUv = aUv;
    vColor = aColor;
    vMatType = aMatType;
    vLightSpacePos = uLightSpace * world;
    gl_Position = uVP * world;
}
"""

    const val MAIN_FRAGMENT_SHADER = """#version 300 es
precision mediump float;

in vec3 vWorldPos;
in vec3 vNormal;
in vec2 vUv;
in vec3 vColor;
in float vMatType;
in highp vec4 vLightSpacePos;

uniform sampler2D uShadowMap;
uniform vec2 uShadowTexelSize;

uniform vec3 uColorTint;
uniform vec3 uEmissive;
uniform highp float uTime;

uniform vec3 uCameraPos;
uniform vec3 uLightDir;
uniform vec3 uLightColor;
uniform vec3 uFogColor;
uniform vec3 uTorchColor;
uniform vec3 uPlayerPos;
uniform vec3 uExitPos;

uniform vec4 uWaves[4];       // xy = world xz origin, z = currentRadius, w = maxRadius
uniform vec4 uWaveMeta[4];    // x = trailLength, y = kind (0 sonar, 1 splash, 2 ripple), z = active
uniform vec4 uEnemySpots[4];  // xy = enemy xz, z = angleRad, w = state
uniform vec4 uTorches[4];     // xyz = torch world pos, w = active (1 or 0)

out vec4 fragColor;

float calcShadow3Tap(vec4 lightSpacePos, vec3 normal, vec3 lightDir) {
    vec3 proj = lightSpacePos.xyz / lightSpacePos.w;
    proj = proj * 0.5 + 0.5;
    if (proj.z > 1.0 || proj.x < 0.0 || proj.x > 1.0 || proj.y < 0.0 || proj.y > 1.0) {
        return 0.0;
    }

    float bias = max(0.005 * (1.0 - max(dot(normal, lightDir), 0.0)), 0.0014);
    float d = proj.z - bias;
    float s = (d > texture(uShadowMap, proj.xy).r) ? 1.0 : 0.0;
    s += (d > texture(uShadowMap, proj.xy + vec2(uShadowTexelSize.x, uShadowTexelSize.y)).r) ? 1.0 : 0.0;
    s += (d > texture(uShadowMap, proj.xy + vec2(-uShadowTexelSize.x, -uShadowTexelSize.y)).r) ? 1.0 : 0.0;
    return s * 0.3333;
}

void main() {
    vec3 baseCol = vColor * uColorTint;

    // Emissive trim, visors, torch flames, conduits, and crystals pop vibrantly
    if (vMatType > 1.5 && vMatType < 2.5) {
        float pulse = 1.25 + 0.20 * sin(uTime * 3.5 + vWorldPos.x * 1.7 + vWorldPos.z * 1.3);
        fragColor = vec4(baseCol * pulse + uEmissive, 1.0);
        return;
    }

    vec3 N = normalize(vNormal);
    vec3 V = normalize(uCameraPos - vWorldPos);
    vec3 L = normalize(uLightDir);
    bool isWater = (vMatType > 0.5 && vMatType < 1.5);
    bool isWall = (vMatType > 2.5);
    bool isFloorTile = (vMatType < 0.5 && N.y > 0.85);

    // Crisp segmented stone tile grout lines on dry corridor tiles
    if (isFloorTile) {
        vec2 tileUvDist = min(vUv, 1.0 - vUv);
        float tileSeam = smoothstep(0.0, 0.042, min(tileUvDist.x, tileUvDist.y));
        baseCol *= mix(0.32, 1.0, tileSeam);
    }

    // Subtle stone masonry height gradient + dark corner bevels on walls
    if (isWall) {
        float hShade = clamp(0.72 + vWorldPos.y * 0.18, 0.70, 1.15);
        vec2 wallUvDist = min(vUv, 1.0 - vUv);
        float panelSeam = smoothstep(0.0, 0.035, min(wallUvDist.x, wallUvDist.y));
        baseCol *= hShade * mix(0.62, 1.0, panelSeam);
    }

    // Rich animated water ripples + shimmering colorful caustics
    vec3 causticGlow = vec3(0.0);
    if (isWater) {
        float w1 = sin(vWorldPos.x * 7.2 + uTime * 2.8) * cos(vWorldPos.z * 6.4 - uTime * 2.1);
        float w2 = sin((vWorldPos.x + vWorldPos.z) * 10.5 - uTime * 3.4);
        N = normalize(N + vec3(w1 * 0.18 + w2 * 0.09, 0.0, w2 * 0.18 - w1 * 0.09));
        float cBase = clamp(0.5 + 0.5 * sin(vWorldPos.x * 5.2 + w2 * 2.3) * cos(vWorldPos.z * 5.2 - w1 * 2.3), 0.0, 1.0);
        float caustic = cBase * cBase;
        causticGlow = (baseCol * 0.72 + vec3(0.10, 0.52, 0.64)) * caustic;
    }

    // 1. Directional Light + 3-Tap Soft PCF Shadows (skip shadow & specular when facing away)
    float diff = max(dot(N, L), 0.0);
    float shadow = (diff > 0.01) ? calcShadow3Tap(vLightSpacePos, N, L) : 0.0;
    float spec = 0.0;
    if (diff > 0.01 && shadow < 0.95) {
        vec3 H = normalize(L + V);
        float nh = max(dot(N, H), 0.0);
        float nh2 = nh * nh;
        float nh4 = nh2 * nh2;
        float nh16 = nh4 * nh4 * nh4 * nh4;
        spec = (isWater ? (nh16 * nh16 * 1.15) : (nh16 * 0.34));
    }

    vec3 ambient = baseCol * (vec3(0.14) + uLightColor * 0.16);
    vec3 dirContrib = (1.0 - shadow * 0.88) * (baseCol * diff * uLightColor + uLightColor * spec);

    // 2. Player Tactical Cyan-Aqua Lantern Light
    vec3 toPlayer = (uPlayerPos + vec3(0.0, 1.05, 0.0)) - vWorldPos;
    vec3 playerLight = vec3(0.0);
    if (abs(toPlayer.x) < 6.8 && abs(toPlayer.z) < 6.8) {
        float pDist = length(toPlayer);
        if (pDist < 6.8) {
            float pAtten = 1.0 - (pDist * 0.147);
            pAtten *= pAtten;
            float pDiff = max(dot(N, toPlayer / max(pDist, 0.001)), 0.0);
            playerLight = baseCol * pDiff * pAtten * vec3(0.55, 0.98, 1.22);
        }
    }

    // 3. Biome-Tinted Torch Pools (bounding-box early reject -> break early)
    vec3 torchContrib = vec3(0.0);
    float flicker = 0.91 + 0.09 * sin(uTime * 11.0 + vWorldPos.x * 3.0);
    for (int t = 0; t < 4; t++) {
        if (uTorches[t].w < 0.5) break;
        vec3 toTorch = uTorches[t].xyz - vWorldPos;
        if (abs(toTorch.x) >= 5.6 || abs(toTorch.z) >= 5.6) continue;
        float tDist = length(toTorch);
        if (tDist < 5.6) {
            float att = 1.0 - tDist * 0.1785;
            att *= att;
            float tDiff = max(dot(N, toTorch / max(tDist, 0.001)), 0.0);
            torchContrib += baseCol * tDiff * att * uTorchColor * flicker;
        }
    }

    // 4. Exit Emerald Portal Point Light
    vec3 toExit = (uExitPos + vec3(0.0, 1.0, 0.0)) - vWorldPos;
    vec3 exitLight = vec3(0.0);
    if (abs(toExit.x) < 6.0 && abs(toExit.z) < 6.0) {
        float eDist = length(toExit);
        if (eDist < 6.0) {
            float eAtten = 1.0 - (eDist * 0.1667);
            eAtten *= eAtten;
            exitLight = baseCol * max(dot(N, toExit / max(eDist, 0.001)), 0.0) * eAtten * vec3(0.24, 1.38, 0.58);
        }
    }

    // 5. Sentinel Ground Spotlight Cones (bounding-box early reject -> break early)
    vec3 spotContrib = vec3(0.0);
    for (int k = 0; k < 4; k++) {
        if (uEnemySpots[k].w < -0.5) break;
        vec2 toFrag = vWorldPos.xz - uEnemySpots[k].xy;
        if (abs(toFrag.x) >= 5.2 || abs(toFrag.y) >= 5.2) continue;
        float dist = length(toFrag);
        if (dist < 5.2 && dist > 0.05) {
            vec2 dir = vec2(cos(uEnemySpots[k].z), sin(uEnemySpots[k].z));
            float cone = smoothstep(0.76, 0.96, dot(toFrag / dist, dir));
            if (cone > 0.001) {
                float rAtt = 1.0 - dist * 0.1923;
                vec3 sCol = uEnemySpots[k].w > 1.5
                    ? vec3(1.38, 0.16, 0.28)
                    : (uEnemySpots[k].w > 0.5 ? vec3(1.28, 0.88, 0.14) : vec3(1.18, 0.24, 0.22));
                spotContrib += sCol * cone * rAtt * rAtt * 1.05;
            }
        }
    }

    // 6. Sonar Ping & Water Splash Wave Illumination + Neon Edge Wireframe (bounding-box early reject -> break early)
    vec3 waveGlow = vec3(0.0);
    for (int k = 0; k < 4; k++) {
        if (uWaveMeta[k].z < 0.5) break;
        vec2 dVec = vWorldPos.xz - uWaves[k].xy;
        float wMax = min(uWaves[k].z, uWaves[k].w);
        if (abs(dVec.x) > wMax || abs(dVec.y) > wMax) continue;
        float dist = length(dVec);
        float behind = uWaves[k].z - dist;
        if (behind >= 0.0 && dist <= uWaves[k].w) {
            float trail = max(uWaveMeta[k].x, 0.01);
            if (behind <= trail) {
                float rInv = clamp(1.0 - behind / trail, 0.0, 1.0);
                float residual = rInv * rInv;
                float edge = 1.0 - smoothstep(0.0, 0.65, behind);
                float rangeFade = 1.0 - smoothstep(max(uWaves[k].w - 1.6, 0.0), uWaves[k].w, dist);
                vec2 uvDist = min(vUv, 1.0 - vUv);
                float wire = 1.0 - smoothstep(0.0, 0.065, min(uvDist.x, uvDist.y));
                float boost = isWall ? (0.44 + wire * 1.25) : (0.34 + wire * 0.58);

                vec3 wCol = uWaveMeta[k].y > 1.5
                    ? vec3(0.35, 0.92, 1.0)
                    : (uWaveMeta[k].y > 0.5
                        ? mix(vec3(1.00, 0.18, 0.30), vec3(0.18, 0.94, 1.0), edge * 0.45)
                        : vec3(0.0, 1.00, 0.92));
                waveGlow += wCol * (residual * 0.72 + edge * 1.18) * boost * rangeFade;
            }
        }
    }

    vec3 fresnelWater = vec3(0.0);
    if (isWater) {
        float f = 1.0 - max(dot(N, V), 0.0);
        fresnelWater = (baseCol * 0.35 + vec3(0.08, 0.32, 0.40)) * (f * f * f);
    }

    vec3 color = ambient + dirContrib + playerLight + torchContrib + exitLight + spotContrib + waveGlow + causticGlow + fresnelWater + uEmissive;

    // Biome-tinted atmospheric depth fog in far distance
    float camDist = length(vWorldPos.xz - uPlayerPos.xz);
    float fogFactor = clamp(1.0 - max(camDist - 2.5, 0.0) * 0.048, 0.34, 1.0);
    color = mix(uFogColor, color, fogFactor);

    fragColor = vec4(color, 1.0);
}
"""

    const val UNLIT_VERTEX_SHADER = """#version 300 es
layout(location = 0) in vec3 aPos;
uniform mat4 uMVP;
void main() {
    gl_Position = uMVP * vec4(aPos, 1.0);
}
"""

    const val UNLIT_FRAGMENT_SHADER = """#version 300 es
precision mediump float;
uniform vec4 uColor;
out vec4 fragColor;
void main() {
    fragColor = uColor;
}
"""
  }
}

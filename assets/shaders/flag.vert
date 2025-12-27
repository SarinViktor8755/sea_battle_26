#version 100

attribute vec4 a_position;
attribute vec4 a_color;
attribute vec2 a_texCoord0;

uniform mat4 u_projTrans;
uniform float u_time;
uniform float u_amplitude;
uniform float u_frequency;
uniform float u_speed;

varying vec4 v_color;
varying vec2 v_texCoord;


void main() {
    v_color = a_color;
    v_texCoord = a_texCoord0;

    vec2 center = vec2(0.4 + sin(u_time * 0.3) * 0.1, 0.5);
    float dist = length(a_texCoord0 - center);

    float sink = -exp(-dist * 15.0) * 1.3;
    float wave = sin(dist * u_frequency * 2.0 + u_time * u_speed * 1.0) *
              u_amplitude * (3.0 - dist);

    vec4 pos = a_position;
    pos.y += sink + wave;
    pos.x += wave * 0.7;

    gl_Position = u_projTrans * pos;
}

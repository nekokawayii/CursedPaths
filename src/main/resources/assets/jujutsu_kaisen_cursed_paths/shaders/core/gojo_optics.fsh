#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform mat4 InverseViewProjection;
uniform mat4 ViewProjection;
uniform vec2 FrameSize;
uniform int LightCount;
uniform float Intensity;
uniform vec4 Light0, Light1, Light2, Light3;
uniform vec4 Tint0, Tint1, Tint2, Tint3;
uniform vec4 Shadow0, Shadow1, Shadow2, Shadow3;
uniform vec4 Lens0, Lens1, Lens2, Lens3;
in vec2 uv;
out vec4 fragColor;
const float RANGE = 34.0;
vec3 reconstruct(vec2 p, float depth) {
    vec4 v = InverseViewProjection * vec4(p*2.0-1.0,depth*2.0-1.0,1.0);
    return v.xyz/v.w;
}
vec2 octa(vec3 d) {
    d /= max(0.0001,abs(d.x)+abs(d.y)+abs(d.z));
    vec2 signs = vec2(d.x>=0.0?1.0:-1.0,d.y>=0.0?1.0:-1.0);
    if(d.z<0.0)d.xy=(1.0-abs(d.yx))*signs;
    return d.xy*.5+.5;
}
float visibility(int index, vec3 point, vec4 origin) {
    // 阴影图尚未轮到预算时先保留照明，下一刻自动补遮挡，不能把新光源直接关掉。
    if(origin.w<.5)return 1.0;
    vec3 ray=point-origin.xyz;
    float distance=length(ray);
    vec2 coord=clamp(octa(ray),vec2(.5/48.0),vec2(47.5/48.0));
    vec2 encoded=texture(Sampler2,vec2((float(index)+coord.x)/4.0,coord.y)).rg;
    float obstacle=(encoded.r*65280.0+encoded.g*255.0)/65535.0*RANGE;
    // 角度分辨率产生的偏差随距离增长；不是忽略墙体的径向光晕。
    return 1.0-smoothstep(obstacle+.08,obstacle+.16+distance*.008,distance);
}
// 对当前可见几何再做短程接触阴影，补足方向深度图的边缘，也让实体投下接触阴影。
float contactShadow(vec3 point,vec3 light) {
    vec3 ray=light-point;float distance=length(ray);
    for(int j=1;j<=10;j++) {
        float t=float(j)/11.0;
        vec3 q=point+ray*t;
        vec4 clip=ViewProjection*vec4(q,1.0);
        if(clip.w<=0.0)continue;
        vec2 coord=clip.xy/clip.w*.5+.5;
        if(any(lessThan(coord,vec2(0.0)))||any(greaterThan(coord,vec2(1.0))))continue;
        float d=texture(Sampler1,coord).r;
        if(d>=.999999)continue;
        vec3 surface=reconstruct(coord,d);
        float gap=length(q)-length(surface);
        if(gap>.06 && gap<.20+distance*.012)return 0.0;
    }
    return 1.0;
}
void main() {
    vec4 lights[4]=vec4[4](Light0,Light1,Light2,Light3);
    vec4 tints[4]=vec4[4](Tint0,Tint1,Tint2,Tint3);
    vec4 shadows[4]=vec4[4](Shadow0,Shadow1,Shadow2,Shadow3);
    vec4 lenses[4]=vec4[4](Lens0,Lens1,Lens2,Lens3);
    float depth=texture(Sampler1,uv).r;
    vec3 point=reconstruct(uv,depth);
    vec3 gradient=cross(dFdx(point),dFdy(point));
    vec3 normal=gradient/max(length(gradient),.00001);
    if(dot(normal,-point)<0.0)normal=-normal;
    vec2 sampleUV=uv;
    vec3 halo=vec3(0.0), illumination=vec3(0.0);
    float aspect=FrameSize.x/FrameSize.y;
    for(int i=0;i<4;i++) {
        if(i>=LightCount)break;
        vec4 light=lights[i], tint=tints[i], lens=lenses[i];
        vec3 toLight=light.xyz-point;
        float distance=length(toLight);
        if(depth<.999999 && distance<RANGE && distance>light.w*0.85) {
            float falloff=pow(max(0.0,1.0-distance/RANGE),2.0)/(1.0+distance*distance*.16);
            float diffuse=max(0.0,dot(normal,toLight/max(distance,.0001)));
            float shadow=visibility(i,point+normal*.025,shadows[i]);
            if(shadow>.01 && diffuse>.01)shadow*=contactShadow(point+normal*.04,light.xyz);
            illumination+=tint.rgb*Intensity*falloff*diffuse*shadow;
        }
        if(lens.z<=0.0)continue;
        vec2 delta=(uv-lens.xy)*vec2(aspect,1.0);
        float r=length(delta)/max(lens.z,.00001);
        // 比球体更近的墙和实体保持原样，不能透墙折射前景。
        bool behind=depth>=.999999 || length(point)>lens.w-light.w*.35;
        if(!behind||r>4.5)continue;
        // 近脸蓄力平滑衰减，避免 0.5 格近距离把整屏糊成纯白；中远距离呈现强烈彩色过曝强光
        float nearAtten=smoothstep(0.45,2.4,lens.w);
        // 环形向外扩散的高饱和强光（保留球心本体清晰纹理，彩色高饱和不泛白）
        float rimGlow=exp(-pow(max(0.0,r-0.68),2.0)*0.78)*0.64*nearAtten;
        float outerBloom=exp(-r*r*0.24)*0.38*nearAtten;
        float edgeHot=exp(-pow((r-0.88)/0.30,2.0))*0.22*nearAtten;
        // 细腻电影级横向炫光（高饱和同色光带 + 细亮芯）
        float streakY=exp(-pow(delta.y/max(lens.z*0.08,0.002),2.0));
        float streakX=exp(-abs(delta.x)/max(lens.z*2.4,0.01));
        float flare=streakY*streakX*0.34*nearAtten;
        halo+=tint.rgb*(rimGlow+outerBloom) + mix(tint.rgb,vec3(1.0),0.26)*(edgeHot+flare);
        // 纯爱因斯坦效应：只弯曲爱因斯坦环（r≈1.05）附近一圈极窄背景像素；球内与外围完全不扭曲，无人工亮环。
        if(tint.w>.5 && r>.58 && r<1.62) {
            float ringDist=(r-1.05)/0.165;
            float ringMask=exp(-ringDist*ringDist);
            float bend=0.58*ringMask;
            vec2 radialDir=delta/max(length(delta),.0001);
            vec2 warped=uv-radialDir*vec2(1.0/aspect,1.0)*(bend*lens.z);
            // 不把侧边的前景方块拉进后方透镜；越界钳制避免黑边。
            warped=clamp(warped,1.0/FrameSize,1.0-1.0/FrameSize);
            float warpedDepth=texture(Sampler1,warped).r;
            if(warpedDepth>=.999999||length(reconstruct(warped,warpedDepth))>lens.w)
                sampleUV+=warped-uv;
        }
    }
    vec3 base=texture(Sampler0,clamp(sampleUV,vec2(0.0),vec2(1.0))).rgb;
    // 保留黑暗处的材质纹理，同时让强光照亮周围世界并呈现高饱和耀眼光晕（软压缩防全屏死白）。
    vec3 lit=1.0-exp(-illumination*(base*.82+.32));
    vec3 combined=base+(1.0-base)*lit;
    vec3 softHalo=1.0-exp(-halo*1.25);
    fragColor=vec4(clamp(combined+softHalo*(1.0-combined*0.35),0.0,1.0),1.0);
}

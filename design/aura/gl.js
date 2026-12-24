const hex=h=>[1,3,5].map(i=>parseInt(h.slice(i,i+2),16)/255);
const Aura={list:[],t0:performance.now(),tilt:[0,0],freeze:null,
 async init(){
  const [src,src2]=await Promise.all(['aura.sksl','flow.sksl'].map(async f=>(await fetch('../../android/app/src/main/assets/aura/'+f)).text()));
  const c=this.c=document.createElement('canvas');const g=this.g=c.getContext('webgl',{preserveDrawingBuffer:true,antialias:false});
  const pre='precision highp float;\n#define float2 vec2\n#define float3 vec3\n#define float4 vec4\n#define half4 vec4\n';
  const wrap=s=>pre+s.replace('half4 main(float2 frag)','half4 aura(float2 frag)')+'\nvoid main(){gl_FragColor=aura(vec2(gl_FragCoord.x,uSize.y-gl_FragCoord.y));}';
  const sh=(ty,s)=>{const o=g.createShader(ty);g.shaderSource(o,s);g.compileShader(o);if(!g.getShaderParameter(o,g.COMPILE_STATUS))throw new Error(g.getShaderInfoLog(o));return o};
  const mk=fs=>{const p=g.createProgram();g.bindAttribLocation(p,0,'a');g.attachShader(p,sh(g.VERTEX_SHADER,'attribute vec2 a;void main(){gl_Position=vec4(a,0.,1.);}'));g.attachShader(p,sh(g.FRAGMENT_SHADER,wrap(fs)));g.linkProgram(p);return p};const P1=mk(src),P2=mk(src2);
  g.bindBuffer(g.ARRAY_BUFFER,g.createBuffer());g.bufferData(g.ARRAY_BUFFER,new Float32Array([-1,-1,3,-1,-1,3]),g.STATIC_DRAW);
  g.enableVertexAttribArray(0);g.vertexAttribPointer(0,2,g.FLOAT,false,0,0);
  this.use=k=>{const p=k?P2:P1;g.useProgram(p);this.u=n=>g.getUniformLocation(p,n)};
  document.querySelectorAll('[data-aura],[data-flow]').forEach(el=>{const cv=document.createElement('canvas');cv.className='aura';el.prepend(cv);this.list.push({el,cv,seed:this.list.length*7.3})});
  addEventListener('pointermove',e=>{this.tilt=[(e.clientX/innerWidth-.5)*1.4,(e.clientY/innerHeight-.5)*1.4]});
  const f=()=>{this.draw();if(this.freeze===null)requestAnimationFrame(f)};f();document.body.dataset.ready='1';
 },
 draw(){const t=this.freeze??(performance.now()-this.t0)/1000;for(const o of this.list){const r=o.el.getBoundingClientRect();if(r.bottom<0||r.top>innerHeight+50&&this.freeze===null)continue;this.one(o,t)}},
 one(o,t){const g=this.g,dpr=devicePixelRatio||1,el=o.el,w=Math.round(el.offsetWidth*dpr),h=Math.round(el.offsetHeight*dpr);if(!w||!h)return;
  if(this.c.width!==w||this.c.height!==h){this.c.width=w;this.c.height=h}if(o.cv.width!==w||o.cv.height!==h){o.cv.width=w;o.cv.height=h}
  g.viewport(0,0,w,h);this.use(!!el.dataset.flow);if(el.dataset.flow){const s=FLOW[el.dataset.flow],u=this.u;g.uniform2f(u('uSize'),w,h);g.uniform1f(u('uTime'),t+o.seed);g.uniform2f(u('uTilt'),...this.tilt);g.uniform1f(u('uPx'),dpr);for(const [k,v] of [['uA',s.a],['uB',s.b],['uC',s.c],['uBase',s.base]])g.uniform3f(u(k),...hex(v));g.uniform4f(u('uOrb'),...(el.dataset.orb||'0,0,0,0').split(',').map(Number));g.uniform2f(u('uFade'),...(el.dataset.fade||'2,3').split(',').map(Number));g.uniform1f(u('uGrain'),.04);g.drawArrays(g.TRIANGLES,0,3);o.cv.getContext('2d').drawImage(this.c,0,0);return}
  const s=AURA[el.dataset.aura],u=this.u;if(!s)throw new Error('no preset '+el.dataset.aura);
  g.uniform2f(u('uSize'),w,h);g.uniform1f(u('uRadius'),(parseFloat(el.dataset.r||28))*dpr);g.uniform1f(u('uTime'),t+o.seed);g.uniform2f(u('uTilt'),...this.tilt);g.uniform1f(u('uPx'),dpr);
  g.uniform4f(u('uInset'),...s.in);g.uniform1f(u('uBlur'),s.blur);g.uniform1f(u('uFlow'),s.flow??.05);
  for(const [k,v] of [['uCore',s.core],['uDeep',s.deep],['uMid',s.mid],['uRim',s.rim],['uRim2',s.rim2],['uBlob',s.blob||'#000000']])g.uniform3f(u(k),...hex(v));
  g.uniform4f(u('uBlobAt'),...(s.at||[.5,.5,.1,0]));g.uniform1f(u('uGrain'),.032);g.uniform1f(u('uHalo'),s.halo??.25);g.uniform1f(u('uEdge'),parseFloat(el.dataset.edge||.16));
  g.drawArrays(g.TRIANGLES,0,3);o.cv.getContext('2d').drawImage(this.c,0,0)}};

// Superellipse-cornered outline, the same curve the shader's distance field uses.
function squircle(w,h,r){r=Math.min(r,w/2,h/2);const e=2/2.6,N=14,pts=[];const c=(cx,cy,a0)=>{for(let i=0;i<=N;i++){const a=a0+i/N*Math.PI/2,x=Math.cos(a),y=Math.sin(a);pts.push([cx+Math.sign(x)*Math.abs(x)**e*r,cy+Math.sign(y)*Math.abs(y)**e*r])}};
 c(w-r,h-r,0);c(r,h-r,Math.PI/2);c(r,r,Math.PI);c(w-r,r,Math.PI*1.5);return 'M'+pts.map(p=>p.map(v=>v.toFixed(2)).join(' ')).join('L')+'Z'}
function clipAll(){document.querySelectorAll('[data-r]').forEach(el=>{el.style.clipPath=`path('${squircle(el.offsetWidth,el.offsetHeight,+el.dataset.r)}')`})}

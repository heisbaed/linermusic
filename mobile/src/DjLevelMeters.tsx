import {useEffect,useRef} from 'react';
import {useApp} from './AppContext';
export function DjLevelMeters(){
 const {prefs,playback}=useApp(),bars=useRef<Array<HTMLElement|null>>([]),peaks=useRef<Array<HTMLElement|null>>([]),frame=useRef<HTMLDivElement>(null);
 useEffect(()=>{
  let timer=0,last=0;const held=[0,0],until=[0,0];
  const scale=(value:number)=>value>0?Math.max(0,Math.min(100,(20*Math.log10(value)+48)/48*100)):0;
  const tick=(now:number)=>{if(document.hidden)return;if(now-last>=65){last=now;try{const values=JSON.parse(window.CineAndroid?.djLevels?.()||'{}');frame.current?.setAttribute('data-available',String(!!values.available));[values.a||0,values.b||0].forEach((value:number,i)=>{const peak=i===0?values.peakA||0:values.peakB||0;if(peak>=held[i]){held[i]=peak;until[i]=now+450;}else if(now>until[i])held[i]=Math.max(peak,held[i]-.035);if(bars.current[i])bars.current[i]!.style.height=scale(value)+'%';if(peaks.current[i])peaks.current[i]!.style.bottom=scale(held[i])+'%';});}catch{}}timer=requestAnimationFrame(tick);};
  const resume=()=>{cancelAnimationFrame(timer);timer=requestAnimationFrame(tick);};document.addEventListener('visibilitychange',resume);resume();return()=>{cancelAnimationFrame(timer);document.removeEventListener('visibilitychange',resume);};
 },[prefs.reducedMotion]);
 return <div className="onyx-level-meters" ref={frame} role="img" aria-label={playback.player.remoteDeviceId?'Deck audio levels are shown on the playback device':'Live Deck A and Deck B output levels'}>{['A','B'].map((deck,i)=><div className="onyx-level-channel" key={deck}><small>{deck}</small><div className="onyx-level-track"><div className="onyx-level-fill" ref={e=>{bars.current[i]=e;}}/><i className="onyx-level-peak" ref={e=>{peaks.current[i]=e;}}/><div className="onyx-level-segments"/></div><small>−∞</small></div>)}</div>;
}


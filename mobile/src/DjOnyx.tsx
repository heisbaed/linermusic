import {DjLevelMeters} from './DjLevelMeters';
import {useEffect,useRef,useState} from 'react';
import {useApp} from './AppContext';
import {Action,Brand,Cover,Sheet} from './ui';
import {Icon} from './Icons';
import {SeekBar} from './Player';
import {DjRecord} from './DjRecord';
import {displaySongTitle} from './catalogQuality';
import {control} from './native';
import {nextDeckSlots,crossfaderToIncoming,type DeckSlots} from './djDecks';
import type {Song} from './types';
import './dj-onyx.css';

interface Props{tv:boolean;busy:boolean;stage:string;error:string;notice?:string;seconds:number;onBack:()=>void;onAsk:()=>void;onOptions:()=>void;onMix:()=>void;onQueue:()=>void;onSong:(song:Song)=>void;onStart:()=>void;onReplace:()=>void;replacing:boolean;onSteer:()=>void;seed?:Song}
export function DjOnyx(props:Props){
 const app=useApp(),{player,queue}=app.playback,current=player.track,isSession=!!current?.djSession,playing=player.status==='playing',speaking=!!player.djSpeaking;
 const index=queue.findIndex(song=>song.id===current?.id),next=isSession?(player.preparedNext||queue[index+1]):undefined;
 const deckSlots=useRef<DeckSlots>({active:0});deckSlots.current=nextDeckSlots(deckSlots.current,current?.id,next?.id,player.mixing?player.mixingFrom?.id:undefined);
 const deck=player.track?.djDeck??player.mixDeck??deckSlots.current.active;
 const faderPosition=player.mixing?(deck===1?player.mixProgress||0:1-(player.mixProgress||0)):deck;
 const [studio,setStudio]=useState(false);
 const active=current||props.seed;
 const status=props.busy?props.stage:speaking?'Dj Cine is speaking':player.djMixing?'Blending tracks':isSession?current?.djRequest||'Your session':'Make it your session';
 const actions={...props,onExpand:()=>setStudio(true)};
 return <>
  <section className={`screen dj-session onyx-page${props.tv?' dj-session-tv tv-page':''}`} aria-label="Dj Cine" data-session={isSession} data-busy={props.busy}>
   {props.tv&&<DjAtmosphere current={active} next={next}/> }
   <OnyxHeader {...actions}/>
   {props.tv?<OnyxConsole {...props}/>:<div className="onyx-mobile-content">
    <div className="onyx-mobile-record"><DjRecord song={active} spinning={isSession&&playing&&!speaking}/><button className="onyx-expand" onClick={()=>setStudio(true)} aria-label="Open landscape DJ studio"><Icon name="tv" size={18}/><span>Studio</span></button></div>
    <div className="onyx-track"><button className="onyx-track-open" onClick={active?app.openPlayer:props.onAsk}><strong>{active?displaySongTitle(active.title,active.artist):'Your music. Your moment.'}</strong><span>{active?.artist||'Choose a mood, artist or song'}</span></button>{active&&<><Action icon="heart" label={app.isFavorite(active.id)?'Remove from Favorites':'Add to Favorites'} active={app.isFavorite(active.id)} onClick={()=>app.toggleFavorite(active)}/><Action icon="more" label={`Song options for ${active.title}`} onClick={()=>props.onSong(active)}/></>}</div>
    {current&&<SeekBar compact/>}
    <div className="onyx-session-line" role={props.busy?'status':undefined}>{props.busy&&<span className="spinner"/>}<span>{status}</span><DjMeasurements song={current}/></div>
    {isSession?<><div className="onyx-transport"><Action icon="sparkles" label="Steer this DJ session" onClick={props.onSteer}/><Action icon="previous" label="Previous song" onClick={app.playback.previous}/><button className="onyx-play" aria-label={playing||speaking?'Pause DJ':'Play DJ'} onClick={app.playback.toggle}>{player.status==='loading'&&!speaking?<span className="spinner"/>:<Icon name={playing||speaking?'pause':'play'} size={26}/>}</button><Action icon="next" label="Next song" onClick={app.playback.next}/><Action icon="queue" label="Open DJ queue" onClick={props.onQueue}/></div><div className="onyx-deck-buttons onyx-mobile-deck-buttons"><button disabled={!['playing','paused'].includes(player.status)} aria-label="Cue current song: return to start and pause" onClick={()=>control('cue')}>CUE</button><button aria-label={app.playback.repeat==='one'?'Loop 1 on: turn off repeat':'Loop this song'} aria-pressed={app.playback.repeat==='one'} onClick={()=>app.playback.setRepeat(app.playback.repeat==='one'?'off':'one')}><Icon name="repeat_one" size={16}/><span>1</span></button><Crossfader active={deck} position={faderPosition} mixing={!!player.mixing}/></div></>:<button className="onyx-start" disabled={props.busy} onClick={props.onStart}><Icon name="play" size={18}/>{props.busy?'Choosing your music':'Start Dj Cine'}</button>}
    <div className="onyx-mobile-actions"><button className="onyx-ask dj-ask-bar" onClick={props.onAsk}><Icon name="sparkles" size={19}/><span>Ask Dj Cine</span></button><button className="onyx-mix" onClick={props.onMix}><Icon name="equalizer" size={18}/>{props.seconds?props.seconds+' s blend':'Mixing off'}<Icon name="chevron_down" size={14}/></button></div>
    {next&&<div className="onyx-next"><button className="onyx-next-info" onClick={props.onQueue}><Cover song={next}/><span><small>{player.preparedNext?.id===next.id&&player.nextReady?'Ready next':'Up next'}</small><strong>{displaySongTitle(next.title,next.artist)}</strong></span></button><Action icon="refresh" label={props.replacing?'Replacing next song':'Replace next song'} disabled={props.replacing||props.busy||!app.online} onClick={props.onReplace}/><Action icon="more" label={`Song options for ${next.title}`} onClick={()=>props.onSong(next)}/></div>}
   </div>}
   {!!props.error&&<button className="onyx-status-note" onClick={props.onAsk}><Icon name="info" size={16}/><span>{props.error}</span><Icon name="chevron_right" size={16}/></button>}
  </section>
  {studio&&<Sheet title="Dj Cine Studio" full header={false} className="onyx-studio-scrim" onClose={()=>setStudio(false)}><OnyxImmersive {...props} onBack={()=>setStudio(false)}/></Sheet>}
 </>;
}
function OnyxHeader(props:Props&{onExpand?:()=>void}){
 return <header className="onyx-header"><Action icon="back" label="Back" onClick={props.onBack}/><div className="onyx-brand"><Brand compact/><span>Dj Cine</span></div>{props.tv&&<button className="onyx-ask" onClick={props.onAsk}><Icon name="sparkles" size={18}/><span>Ask Dj Cine</span></button>}{props.tv&&<Action icon="queue" label="Open DJ queue" onClick={props.onQueue}/>}<Action icon="more" label="DJ preferences" onClick={props.onOptions}/></header>;
}
function OnyxImmersive(props:Props){useEffect(()=>{if(!props.tv)window.CineAndroid?.djStudio?.(true);return()=>{if(!props.tv)window.CineAndroid?.djStudio?.(false);};},[props.tv]);return <section className="onyx-immersive"><OnyxHeader {...props} tv/><OnyxConsole {...props}/></section>;}
function OnyxConsole(props:Props){
 const app=useApp(),{player,queue}=app.playback,current=player.track,isSession=!!current?.djSession,playing=player.status==='playing',mixing=!!player.mixing;
 const at=queue.findIndex(song=>song.id===current?.id),next=isSession?(player.preparedNext||queue[at+1]):undefined;
 const slots=useRef<DeckSlots>({active:0});
 slots.current=nextDeckSlots(slots.current,current?.id,next?.id,mixing?player.mixingFrom?.id:undefined);
 const active=player.track?.djDeck??player.mixDeck??slots.current.active,other=mixing?player.mixingFrom:next,decks=active===0?[current||props.seed,other]:[other,current||props.seed];
 const blend=mixing?(active===1?player.mixProgress||0:1-(player.mixProgress||0)):active;
 return <div className="onyx-console"><div className="onyx-decks">{decks.map((song,side)=><section key={side} className="onyx-deck" aria-label={`Deck ${side===0?'A':'B'}`} data-active={side===active}>
  <div className="onyx-deck-heading"><span className="onyx-deck-status" data-active={side===active}>{!song?'Not loaded':side===active?(player.djSpeaking?'Speaking':playing?'Playing':player.status==='loading'?'Preparing':current?'Paused':'Selected'):mixing?'Fading out':player.preparedNext?.id===song.id&&player.nextReady?'Ready':'Up next'}</span><DjMeasurements song={song}/><span className="onyx-deck-letter">{side===0?'A':'B'}</span></div>
  <DjRecord song={song} spinning={isSession&&playing&&(side===active||mixing)&&!player.djSpeaking} side={side===0?'left':'right'}/>
  <div className="onyx-deck-track"><div><strong>{song?displaySongTitle(song.title,song.artist):'Your next selection'}</strong><span>{song?.artist||'Choose music with Dj Cine'}</span></div>{song&&<><Action icon="heart" label={app.isFavorite(song.id)?'Remove from Favorites':'Add to Favorites'} active={app.isFavorite(song.id)} onClick={()=>app.toggleFavorite(song)}/><Action icon="more" label={`Song options for ${song.title}`} onClick={()=>props.onSong(song)}/></>}</div>
  {song&&isSession&&<div className="onyx-deck-buttons"><button className="onyx-deck-play" aria-label={side===active?(playing||player.djSpeaking?'Pause DJ':'Play DJ'):'Play next song'} onClick={side===active?app.playback.toggle:app.playback.next} disabled={mixing&&side!==active}><Icon name={side===active&&(playing||player.djSpeaking)?'pause':'play'} size={19}/></button><button disabled={side===active?!['playing','paused'].includes(player.status):!player.nextReady||mixing} aria-label={side===active?'Cue current song: return to start and pause':'Cue next song and pause'} onClick={()=>control(side===active?'cue':'cuenext')}>CUE</button>{side===active?<button aria-label={app.playback.repeat==='one'?'Loop 1 on: turn off repeat':'Loop this song'} aria-pressed={app.playback.repeat==='one'} onClick={()=>app.playback.setRepeat(app.playback.repeat==='one'?'off':'one')}><Icon name="repeat_one" size={16}/>LOOP 1</button>:<button disabled={props.busy||props.replacing||!app.online||mixing} onClick={props.onReplace}><Icon name="refresh" size={16}/>{props.replacing?'Finding':'Replace'}</button>}<button onClick={props.onMix}>MIX</button></div>}
 </section>)}<DjLevelMeters/></div><div className="onyx-console-bottom">
  <button className="onyx-mix" onClick={props.onMix}><Icon name="equalizer" size={18}/>{props.seconds?props.seconds+' s blend':'Mixing off'}<Icon name="chevron_down" size={14}/></button>
  <Crossfader active={active} position={blend} mixing={mixing}/>
  {isSession?<div className="onyx-console-transport"><Action icon="previous" label="Previous song" onClick={app.playback.previous}/><Action icon="sparkles" label="Steer this DJ session" onClick={props.onSteer}/><Action icon="next" label="Next song" onClick={app.playback.next}/></div>:<button className="onyx-start" disabled={props.busy} onClick={props.onStart}><Icon name="play" size={18}/>Start Dj Cine</button>}
 </div>{current&&<div className="onyx-console-seek"><SeekBar compact/></div>}<div className="onyx-console-status" role={props.busy?'status':undefined}>{props.busy?props.stage:isSession?current?.djRequest:'A mood, an artist, a moment.'}</div></div>;
}
function Crossfader({active,position,mixing}:{active:0|1;position:number;mixing:boolean}){
 const {playback,prefs}=useApp(),{player}=playback;
 const allowed=!!player.track?.djSession&&player.status==='playing'&&!player.djSpeaking&&(mixing||playback.repeat!=='one'&&!!player.nextReady&&!!player.preparedNext&&player.preparedNext.id!==player.track.id&&!player.preparedNext.djIntro);
 const input=useRef<HTMLInputElement>(null),cap=useRef<HTMLElement>(null),dragging=useRef(false),[draft,setDraft]=useState<number|null>(null);
 function release(){if(!dragging.current)return;dragging.current=false;control('mixresume');setDraft(null);}
 useEffect(()=>{if(!mixing&&!dragging.current)setDraft(null);},[mixing,player.track?.id]);
 useEffect(()=>{
  if(!mixing||player.mixManual||!player.mixRemainingMs||prefs.reducedMotion==='on'||prefs.reducedMotion==='system'&&matchMedia('(prefers-reduced-motion: reduce)').matches)return;
  const initial=player.mixProgress||0,started=performance.now(),remaining=player.mixRemainingMs;let frame=0;
  const step=()=>{if(dragging.current||document.hidden)return;const progress=Math.min(1,initial+(1-initial)*(performance.now()-started)/remaining),value=active===1?progress:1-progress;if(cap.current){cap.current.style.transition='none';cap.current.style.left=`${value*100}%`;}if(input.current)input.current.value=String(Math.round(value*100));if(progress<1)frame=requestAnimationFrame(step);};
  frame=requestAnimationFrame(step);return()=>{cancelAnimationFrame(frame);if(cap.current)cap.current.style.transition='';};
 },[mixing,player.mixManual,player.mixProgress,player.mixRemainingMs,active,prefs.reducedMotion]);
 return <div className="onyx-crossfader" data-manual={player.mixManual||dragging.current}><div className="onyx-fader-heading"><span>CROSSFADER</span><span>{player.mixManual?'MANUAL':mixing?'AUTO MIX':allowed?'READY':'AUTO'}</span></div>
  <label className="onyx-fader-control" data-disabled={!allowed}><span className="onyx-fader-rail" aria-hidden="true"/><span className="onyx-fader-ticks" aria-hidden="true"/><span className="onyx-fader-cap-track" aria-hidden="true"><i ref={cap} style={{left:`${(draft??position)*100}%`}}/></span>
   <input ref={input} type="range" min="0" max="100" step="1" value={Math.round((draft??position)*100)} disabled={!allowed} aria-label="A to B audio crossfader" aria-valuetext={`Deck A ${Math.round((1-(draft??position))*100)} percent, Deck B ${Math.round((draft??position)*100)} percent`} onPointerDown={()=>{dragging.current=true;}} onChange={event=>{dragging.current=true;const value=Number(event.target.value)/100;setDraft(value);control('mixposition',crossfaderToIncoming(value,(mixing?active:1-active) as 0|1));}} onPointerUp={release} onPointerCancel={release} onKeyUp={release} onClick={release} onBlur={release}/>
  </label><div className="onyx-fader-ends"><span>A</span><span>B</span></div>
 </div>;
}

function DjAtmosphere({current,next}:{current?:Song|null;next?:Song}) {
 const covers=[current?.cover,next?.cover].filter((src):src is string=>!!src);
 return <div className="onyx-atmosphere" aria-hidden="true"><div className="onyx-atmosphere-light"/>{covers.map((src,index)=><img key={index+'|'+src} className={index===0?'onyx-atmosphere-current':'onyx-atmosphere-next'} src={src} alt="" decoding="async" draggable={false}/>)}<div className="onyx-atmosphere-shade"/><div className="onyx-atmosphere-grain"/></div>;
}

function DjMeasurements({song}:{song?:Song|null}){
 const {playback}=useApp(),{player}=playback,analysis=player.djAnalysis;
 const measured=song?.id===player.track?.id?analysis?.current:song?.id===player.preparedNext?.id?analysis?.next:undefined;
 if(!measured)return null;
 const current=song?.id===player.track?.id,rate=current?player.playbackRate||1:1,key=measured.key;
 return <small className="dj-analysis-label">{measured.confidence>=.62&&measured.bpm>0&&<span>{(measured.bpm*rate).toFixed(1)} BPM</span>}{measured.keyConfidence>=.62&&key>=0&&<span>{['C','C♯','D','E♭','E','F','F♯','G','A♭','A','B♭','B'][key%12]}{key>=12?'m':''}</span>}{current&&Math.abs(rate-1)>.001&&<span>{rate>1?'+':''}{((rate-1)*100).toFixed(1)}%</span>}</small>;
}

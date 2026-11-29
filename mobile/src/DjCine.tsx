import { useEffect, useRef, useState } from 'react';
import { useApp } from './AppContext';
import { Brand, Sheet } from './ui';
import { QueueSheet } from './Player';
import {ConnectControls} from './ConnectControls';
import { Icon } from './Icons';
import { createDjSet, rememberDjSet, type DjSet } from './djEngine';
import { djSessionSongs,djContinuation,withoutDjSession } from './djSession';
import { speakDjIntro } from './djVoice';
import { subscribe,control } from './native';
import { loadSaved, save } from './library';
import { isTvEnvironment } from './spatialNav';
import { genreLabel } from './musicPreferences';
import type { MixStyle,Song } from './types';
import {DjSongActions} from './DjSongActions';
import {MIX_STYLES,mixStyle,savePlaylistMix} from './playlistMix';
import {DjVoicePicker,type DeviceDjVoice} from './DjVoicePicker';
import {previewNaturalVoice,prepareNaturalNarration} from './djNaturalVoice';
import {DjMixControls} from './DjMixControls';
import {defaultDjMix,normalizeDjMix,mixSongOptions,talkInterval,type DjMixSettings,type DjMixProfile} from './djMixSettings';
import {DjOnyx} from './DjOnyx';
import {steerDjRequest,type DjSteering} from './djSteering';
import {rejectDjMood} from './djMood';
import type { RadioMode } from './smartFeatures';
import './dj-cine.css';

export function DjCineLauncher(){const app=useApp();return <button className="dj-launcher" onClick={()=>app.openRoute({kind:'dj'})}><Brand compact/><span><strong>Dj Cine</strong><small>Press play. Find your next sound.</small></span><Icon name="chevron_right" size={20}/></button>;}
type Voices={ready:boolean;languages:string[];offlineLanguages?:string[];voices?:DeviceDjVoice[]};
export function DjCine({seed}:{seed?:Song}){
  const app=useApp(),owner=app.account.user?.localId||'guest',tv=isTvEnvironment();
  const [request,setRequest]=useState(''),[mode,setMode]=useState<RadioMode>('balanced');
  const [language,setLanguage]=useState<'en'|'sw'>(()=>loadSaved('dj-language:'+owner,'en'));
  const [voiceName,setVoiceName]=useState(()=>loadSaved('dj-voice-name:'+owner,''));
  const [voice,setVoice]=useState(()=>loadSaved('dj-voice:'+owner,true)),[commentary,setCommentary]=useState(()=>loadSaved('dj-commentary:'+owner,true));
  const [voiceVolume,setVoiceVolume]=useState(()=>{const value=loadSaved('dj-volume:'+owner,1);return Number.isFinite(value)?Math.max(.1,Math.min(1,value)):1;});
  const [crossfade,setCrossfade]=useState(()=>{const saved=loadSaved('dj-crossfade:'+owner,4);return Number.isFinite(saved)?Math.max(0,Math.min(20,saved)):4;});
  const [curve,setCurve]=useState<MixStyle>(()=>mixStyle(loadSaved('dj-mix-style:'+owner,'smooth')));
  const [mixSettings,setMixSettings]=useState<DjMixSettings>(()=>normalizeDjMix(loadSaved('dj-mix-settings:'+owner,defaultDjMix)));
  const [ai,setAi]=useState(true),[voices,setVoices]=useState<Voices>({ready:false,languages:[]});
  const [mix,setMix]=useState<DjSet|null>(()=>{const old=loadSaved<DjSet|null>('dj-set:'+owner,null);return old?.revision===5&&old.songs?.length?old:null;});
  const [busy,setBusy]=useState(false),[stage,setStage]=useState(''),[error,setError]=useState(''),[listening,setListening]=useState(false),[previewing,setPreviewing]=useState(false);
  const [mixPanel,setMixPanel]=useState(false),[options,setOptions]=useState(false),[queue,setQueue]=useState(false),[composer,setComposer]=useState(false),[steering,setSteering]=useState(false),[replacing,setReplacing]=useState(false),[devices,setDevices]=useState(false);
  const [songActions,setSongActions]=useState<Song|null>(null);
  const refining=useRef<AbortController|null>(null);
  const replacement=useRef<AbortController|null>(null);
  const task=useRef<AbortController|null>(null),mounted=useRef(true),live=useRef(app);live.current=app;
  const current=app.playback.player.track,isSession=!!current?.djSession;
  const playing=app.playback.player.status==='playing',speaking=isSession&&app.playback.player.djSpeaking,mixing=isSession&&app.playback.player.djMixing;
  const localVoiceReady=voices.ready&&voices.languages.includes(language);
  useEffect(()=>{if(!current?.djSession)return;setCrossfade(current.djCrossfadeSeconds??4);setCurve(mixStyle(current.djMixStyle||'smooth'));setVoice(current.djVoice!==false);setVoiceName(current.djVoiceName||'');setLanguage(current.djLanguage||'en');setMixSettings(old=>normalizeDjMix({...old,talk:current.djTalkEvery===0?'quiet':current.djTalkEvery===2?'more':'occasional'}));},[current?.djSession]);
  const anchor=seed||current||app.account.library.recent[0]||app.account.library.favorites[0];
  const prompts=[...new Set([...app.account.library.taste.genres.slice(0,2).map(id=>genreLabel(id)+' discoveries'),...(anchor?[anchor.artist+' and similar artists']:[])])].slice(0,3);
  useEffect(()=>{
    mounted.current=true;
    const refresh=()=>{try{const raw=window.CineAndroid?.djVoiceInfo?.();if(raw)setVoices(JSON.parse(raw));}catch{}};
    refresh();window.addEventListener('focus',refresh);
    const stop=subscribe(event=>{
      if(event.type==='djVoices')setVoices(event.data as unknown as Voices);
      if(event.type==='djVoiceResult'){const text=String(event.data.text||'').slice(0,240);setRequest(text);setComposer(true);setListening(false);}
      if(event.type==='djVoiceCancelled')setListening(false);
      if(event.type==='djNarration'&&event.data.error)setError(String(event.data.error));
    });
    return()=>{mounted.current=false;task.current?.abort();refining.current?.abort();replacement.current?.abort();window.removeEventListener('focus',refresh);stop();};
  },[owner]);
  function start(selected:DjSet,session:string){
    const songs=djSessionSongs(selected,voice,commentary,session,crossfade,curve,voiceVolume,mixSettings,voiceName);
    rememberDjSet(owner,selected);live.current.playback.setRepeat('off');
    live.current.playback.playAll(songs,false,'Dj Cine');setComposer(false);
  }
  async function generate(text=request,requestedMode:RadioMode=mode){
    if(task.current)return;
    if(!app.online){setError('Connect to start a new DJ session.');return;}
    if(voice&&!voiceName.startsWith('natural:')&&voices.ready&&!localVoiceReady&&!app.playback.player.remoteDeviceId){setOptions(true);setError('A voice is not available for this language. Choose another language or open Android voice settings.');return;}
    refining.current?.abort();
    replacement.current?.abort();setReplacing(false);
    const controller=new AbortController(),session=crypto.randomUUID();task.current=controller;refining.current=controller;setBusy(true);setError('');
    let started=false,early:DjSet|null=null;
    const update=(selected:DjSet)=>{
      if(controller.signal.aborted||!mounted.current)return;
      if(!started){early=selected;return;}
      const playback=live.current.playback;
      if(playback.player.track?.djSession!==session)return;
      const at=playback.queue.findIndex(song=>song.id===playback.player.track?.id);
      const kept=playback.queue.slice(0,Math.max(0,at)+1),ids=new Set(kept.map(song=>song.id));
      playback.setQueue([...kept,...djSessionSongs(selected,voice,commentary,session,crossfade,curve,voiceVolume,mixSettings,voiceName).filter(song=>!ids.has(song.id))]);
      setMix(selected);rememberDjSet(owner,selected);
    };
    try{
      const selected=await createDjSet({request:text,seed:anchor,owner,language,mode:requestedMode,ai,favorites:app.account.library.favorites,recent:app.prefs.privateListening?[]:app.account.library.recent,hidden:app.smart.hidden,preferredGenres:app.account.library.taste.genres.map(genreLabel),signal:controller.signal,onRefined:update,progress:value=>{if(!controller.signal.aborted)setStage(value);}});
      if(controller.signal.aborted||!mounted.current)return;
      setMix(selected);rememberDjSet(owner,selected);start(selected,session);started=true;if(early)update(early);
    }catch(reason){if(!controller.signal.aborted)setError(reason instanceof Error?reason.message:'The session could not start. Try again.');}
    finally{if(task.current===controller){task.current=null;if(mounted.current){setBusy(false);setStage('');}}}
  }
  function switchUp(){
    if(!mix){setComposer(true);return;}
    void generate(mix.request);
  }
  async function preview(){
    if(previewing)return;setPreviewing(true);setError('');
    try{if(voiceName.startsWith('natural:'))await previewNaturalVoice(voiceName,language,voiceVolume);else await speakDjIntro(language==='sw'?'Habari! Mimi ni Dj Cine. Tuchague muziki wako.':"Hey, I'm Dj Cine. Let's find your next sound.",language,voiceVolume);}
    catch(reason){setError(reason instanceof Error?reason.message:'The voice could not play.');}
    finally{if(mounted.current)setPreviewing(false);}
  }
  function saveMix(){
    const songs=isSession?app.playback.queue.filter(song=>song.djSession===current?.djSession):mix?.songs||[];
    if(!songs.length)return;
    const id=crypto.randomUUID(),name=('Dj Cine · '+(current?.djRequest||mix?.request||'Session')).slice(0,100);
    const seconds=current?.djCrossfadeSeconds??crossfade;
    const stored=savePlaylistMix(owner,id,{enabled:seconds>0,seconds,style:current?.djMixStyle||curve,transitions:{}});
    app.account.setLibrary(old=>({...old,playlists:[{id,name,songs:songs.map(withoutDjSession),isPublic:false,cover:songs[0]?.cover},...old.playlists]}));
    app.toast(stored?'Session and mixing settings saved.':'Session saved. Mixing settings could not be saved.');
  }
  async function replaceNext(){
    if(!current?.djSession||replacement.current||task.current||!app.online)return;
    if(app.playback.repeat==='one'){app.toast('Turn off Loop 1 to replace the next song.');return;}
    const controller=new AbortController(),session=current.djSession,id=current.id;
    replacement.current=controller;setReplacing(true);setError('');
    try{
      const result=await createDjSet({request:current.djRequest||mix?.request||'more like this',seed:current,owner,language,mode,ai,favorites:app.account.library.favorites,recent:[...app.playback.queue,...app.account.library.recent].slice(0,30),hidden:app.smart.hidden,preferredGenres:app.account.library.taste.genres.map(genreLabel),signal:controller.signal,progress:()=>{}});
      if(controller.signal.aborted||!mounted.current)return;
      const playback=live.current.playback;
      if(playback.player.track?.id!==id||playback.player.track?.djSession!==session){app.toast('The song changed. Try replacing the next song again.');return;}
      const selected=result.songs.find(song=>!playback.queue.some(queued=>queued.id===song.id));
      if(!selected)throw new Error('No different matching song was available. Your queue is unchanged.');
      const songs=[...playback.queue],at=songs.findIndex(song=>song.id===id);
      if(at<0)return;
      const prepared=playback.player.preparedNext?.id,target=prepared?songs.findIndex(song=>song.id===prepared):at+1;
      if(target===at)return;
      songs.splice(target>=0?target:at+1,1,djContinuation([selected],playback.player.track,false)[0]);
      playback.setQueue(songs);app.toast('Next song replaced.');
    }catch(reason){if(!controller.signal.aborted){setError(reason instanceof Error?reason.message:'The next song could not be replaced.');setComposer(true);}}
    finally{if(replacement.current===controller){replacement.current=null;if(mounted.current)setReplacing(false);}}
  }
  function steer(action:DjSteering){const base=current?.djRequest||mix?.request||'more like this';const text=steerDjRequest(base,action);setSteering(false);setRequest(text);const choice=action==='discover'?'discover':mode;if(action==='discover')setMode('discover');void generate(text,choice);}
  function changeVoiceName(name:string){
    setError('');setVoiceName(name);save('dj-voice-name:'+owner,name);window.CineAndroid?.selectDjVoice?.(language,name);
    if(isSession){const p=live.current.playback;p.setQueue(p.queue.map(song=>song.djSession!==p.player.track?.djSession?song:{...song,djVoiceName:name||undefined,...(voice&&song.id===p.player.track?.id?{djIntro:language==='sw'?`Unasikiliza ${song.title}, ya ${song.artist}.`:`You're listening to ${song.title} by ${song.artist}.`,djNarrationId:song.djSession+':voice:'+crypto.randomUUID()}:{} )}));}
  }
  function changeMixSettings(value:DjMixSettings){const next=normalizeDjMix(value);setMixSettings(next);save('dj-mix-settings:'+owner,next);if(isSession)app.playback.setQueue(app.playback.queue.map(song=>song.djSession===current?.djSession?{...song,...mixSongOptions(next)}:song));}
  function applyMixProfile(profile:DjMixProfile){setCrossfade(profile.seconds);setCurve(profile.curve);save('dj-crossfade:'+owner,profile.seconds);save('dj-mix-style:'+owner,profile.curve);const next=normalizeDjMix(profile.settings);setMixSettings(next);save('dj-mix-settings:'+owner,next);if(isSession){app.playback.setQueue(app.playback.queue.map(song=>song.djSession===current?.djSession?{...song,...mixSongOptions(next),djCrossfadeSeconds:profile.seconds,djMixStyle:profile.curve}:song));}}
  function changeTalk(talk:DjMixSettings['talk']){
    const settings=normalizeDjMix({...mixSettings,talk});setMixSettings(settings);save('dj-mix-settings:'+owner,settings);if(!isSession)return;
    const playback=live.current.playback,interval=talkInterval(talk),at=playback.queue.findIndex(song=>song.id===playback.player.track?.id);
    playback.setQueue(playback.queue.map((song,i)=>{
      if(song.djSession!==playback.player.track?.djSession)return song;
      const announce=voice&&interval>0&&(i===at||i>at&&(song.djIndex??i)%interval===0);
      return {...song,...mixSongOptions(settings),djIntro:announce?(language==='sw'?`${i===at?'Unasikiliza':'Tuendelee na'} ${song.title}, ya ${song.artist}.`:`${i===at?"You're listening to":"Next,"} ${song.title} by ${song.artist}.`):undefined,...(i===at?{djNarrationId:song.djSession+':settings:'+crypto.randomUUID()}:{}),djVoice:voice};
    }));
  }
  function changeCrossfade(seconds:number){setCrossfade(seconds);save('dj-crossfade:'+owner,seconds);if(isSession){app.playback.setQueue(app.playback.queue.map(song=>song.djSession===current?.djSession?{...song,djCrossfadeSeconds:seconds}:song));}}
  function changeCurve(style:MixStyle){setCurve(style);save('dj-mix-style:'+owner,style);if(isSession){app.playback.setQueue(app.playback.queue.map(song=>song.djSession===current?.djSession?{...song,djMixStyle:style}:song));}}
  function changeVoice(enabled:boolean,between=commentary){
    setVoice(enabled);setCommentary(between);save('dj-voice:'+owner,enabled);save('dj-commentary:'+owner,between);
    if(!isSession)return;control('djvoice',enabled?1:0);
    const at=app.playback.queue.findIndex(song=>song.id===current?.id);
    app.playback.setQueue(app.playback.queue.map((song,index)=>song.djSession!==current?.djSession?song:{...song,djVoice:enabled,djCommentary:between,...(enabled&&index===at?{djNarrationId:song.djSession+':enabled:'+crypto.randomUUID()}:{}),djIntro:enabled&&(index===at||between&&index>at&&talkInterval(mixSettings.talk)>0&&(song.djIndex??index)%talkInterval(mixSettings.talk)===0)?(song.djLanguage==='sw'?`Tuendelee na ${song.title}, ya ${song.artist}.`:`Next, ${song.title} by ${song.artist}.`):undefined}));
  }
  function changeVoiceVolume(value:number){setVoiceVolume(value);save('dj-volume:'+owner,value);if(isSession){control('djvolume',value);app.playback.setQueue(app.playback.queue.map(song=>song.djSession===current?.djSession?{...song,djVoiceVolume:value}:song));}}
  return <>
    <DjOnyx tv={tv} busy={busy} stage={stage} error={error} notice={mix?.notice} seconds={isSession?(current?.djCrossfadeSeconds??crossfade):crossfade} onBack={app.back} onAsk={()=>setComposer(true)} onOptions={()=>setOptions(true)} onMix={()=>setMixPanel(true)} onQueue={()=>setQueue(true)} onSong={setSongActions} onStart={()=>{const text=request||mix?.request||(anchor?'more like this':'');if(text)void generate(text);else setComposer(true);}} onReplace={()=>void replaceNext()} replacing={replacing} onSteer={()=>setSteering(true)} seed={anchor}/>
    {composer&&<Sheet title="Ask Dj Cine" onClose={()=>setComposer(false)} className="dj-request-sheet"><form onSubmit={event=>{event.preventDefault();void generate();}}><label htmlFor="dj-request">What are you in the mood for?</label><textarea id="dj-request" rows={3} maxLength={240} value={request} onChange={event=>setRequest(event.target.value)} placeholder={language==='sw'?'Hisia, msanii au wimbo…':'Try “heartbreak songs” or “more like this”'}/><div className="dj-request-actions">{window.CineAndroid?.hasDjVoiceInput?.()&&<button className="dj-voice-request" type="button" disabled={listening||busy} onClick={()=>{setListening(true);window.CineAndroid?.listenDj?.(language);}}><Icon name="headphones" size={18}/>{listening?'Listening…':'Speak'}</button>}<button type="submit" className="dj-send" disabled={busy||!request.trim()}>{busy?'Choosing…':'Play request'}<Icon name="arrow_right" size={18}/></button></div>{busy&&<button type="button" className="text-button" onClick={()=>{task.current?.abort();task.current=null;setBusy(false);setStage('');}}>Cancel request</button>}</form><div className="dj-suggestions">{prompts.map(prompt=><button key={prompt} disabled={busy} onClick={()=>setRequest(prompt)}>{prompt}<Icon name="plus" size={15}/></button>)}</div>{error&&<p className="dj-error" role="alert">{error}</p>}</Sheet>}
    {mixPanel&&<Sheet title="Mixing" onClose={()=>setMixPanel(false)} className="dj-mix-panel">
      <div className="dj-mix-duration"><span>Overlap</span><strong>{crossfade?crossfade+' seconds':'Off'}</strong></div>
      <input className="dj-mix-range" aria-label="Crossfade duration in seconds" type="range" min="0" max="20" step="1" value={crossfade} onChange={event=>changeCrossfade(Number(event.target.value))}/>
      <div className="dj-mix-scale"><span>Off</span><span>20 s</span></div>
      <h3>Transition</h3><div className="dj-mix-styles">{MIX_STYLES.map(option=><button key={option.id} aria-pressed={curve===option.id} onClick={()=>changeCurve(option.id)}><Icon name="equalizer" size={20}/><span>{option.name}</span><Icon name={curve===option.id?'check':'chevron_right'} size={18}/></button>)}</div>
      <DjMixControls owner={owner} settings={mixSettings} seconds={crossfade} curve={curve} onChange={changeMixSettings} onProfile={applyMixProfile}/>
      <p className="dj-note">{!crossfade?'Songs play without an overlap.':isSession?'Applies to this session and future DJ sets. The next song blends when it is ready.':'Applies when you start Dj Cine.'} Spoken introductions play between sets.</p>
    </Sheet>}
    {options&&<Sheet title="Your DJ" onClose={()=>setOptions(false)} className="dj-settings"><button className="dj-settings-output" onClick={()=>{setOptions(false);setDevices(true);}}><Icon name="headphones" size={19}/>Playback devices<Icon name="chevron_right" size={18}/></button><h3>Voice language</h3><div className="dj-options">{(['en','sw'] as const).map(value=><button key={value} aria-pressed={language===value} onClick={()=>{setLanguage(value);save('dj-language:'+owner,value);}}>{value==='en'?'English':'Kiswahili'}</button>)}</div><DjVoicePicker language={language} selected={voiceName} voices={app.playback.player.remoteDeviceId?[]:voices.voices||[]} onSelect={changeVoiceName}/><label className="switch-row"><span>Spoken introductions</span><input type="checkbox" role="switch" checked={voice} onChange={event=>changeVoice(event.target.checked)}/></label><h3>DJ commentary</h3><div className="dj-options">{([['quiet','Quiet'],['occasional','Occasional'],['more','More talk']] as const).map(([talk,label])=><button key={talk} aria-pressed={mixSettings.talk===talk} onClick={()=>changeTalk(talk)}>{label}</button>)}</div><label className="dj-volume">Introduction volume<strong>{Math.round(voiceVolume*100)}%</strong><input aria-label="DJ introduction volume" type="range" min="10" max="100" step="5" value={Math.round(voiceVolume*100)} onChange={event=>changeVoiceVolume(Number(event.target.value)/100)}/></label><div className="dj-actions"><button className="secondary-button" disabled={(!voiceName.startsWith('natural:')&&!localVoiceReady)||previewing||voiceName.startsWith('natural:')&&!app.online} onClick={()=>void preview()}>{previewing?'Previewing voice…':'Preview voice'}</button><button className="text-button" onClick={()=>window.CineAndroid?.openDjVoiceSettings?.()}>Android voice settings</button></div>{error&&<p className="form-error" role="alert">{error}</p>}<p className="dj-note">{voiceName.startsWith('natural:')?'Online voices have a limited allowance. A device voice takes over when needed.':localVoiceReady?(voices.offlineLanguages?.includes(language)?'An installed offline voice is ready.':'This voice uses an internet connection.'):'Preparing an installed voice. If none is available, choose another language or check voice settings.'} Volume and language apply to the next introduction.</p><button className="dj-settings-output" onClick={()=>{setOptions(false);setMixPanel(true);}}><Icon name="equalizer" size={19}/>Mixing<span>{crossfade ? crossfade+' s' : 'Off'}</span><Icon name="chevron_right" size={18}/></button><h3>Music selection</h3><div className="dj-options">{(['familiar','balanced','discover'] as const).map(value=><button key={value} aria-pressed={mode===value} onClick={()=>setMode(value)}>{value==='familiar'?'Familiar':value==='balanced'?'Balanced':'Discover'}</button>)}</div><label className="switch-row"><span>AI selection</span><input type="checkbox" role="switch" checked={ai} onChange={event=>setAi(event.target.checked)}/></label>{current?.djMood&&<button className="secondary-button" onClick={()=>{if(rejectDjMood(owner,current)){app.playback.next();setOptions(false);app.toast('This song will be excluded from this mood.');}else app.toast('Could not save your feedback. Try again.');}}>This song doesn’t fit the mood</button>}{mix&&<button className="secondary-button" onClick={saveMix}>Save this session as a playlist</button>}</Sheet>}
    {steering&&<Sheet title="Steer your session" onClose={()=>setSteering(false)} className="dj-steering"><p className="dj-note">Your current song keeps playing while a new selection is prepared.</p><div className="dj-steering-actions">{([['stay','Stay in this mood','A fresh selection with the same request'],['slower','Slower','Lower-energy music in this genre'],['energy','More energy','Lift the energy in this genre'],['discover','Less familiar','Explore different recordings']] as const).map(([id,title,description])=><button key={id} disabled={busy} onClick={()=>steer(id)}><span><strong>{title}</strong><small>{description}</small></span><Icon name="arrow_right" size={18}/></button>)}</div>{current?.djMood&&<button className="secondary-button" onClick={()=>{if(rejectDjMood(owner,current)){app.playback.next();setSteering(false);app.toast('Excluded from this mood.');}else app.toast('Could not save that feedback.');}}>This song does not fit the mood</button>}</Sheet>}
    {devices&&<Sheet title="Listen on" onClose={()=>setDevices(false)}><ConnectControls/></Sheet>}
    {queue&&<QueueSheet onClose={()=>setQueue(false)}/>}
    {songActions&&<DjSongActions song={songActions} onClose={()=>setSongActions(null)}/>}
  </>;
}

import {useState} from 'react';
import {useApp} from './AppContext';
import {Icon} from './Icons';
import {Cover,Sheet} from './ui';
import {isAndroid} from './native';
import {applyPlaylistMix,loadPlaylistMix,savePlaylistMix,MIX_STYLES,transitionKey,type PlaylistMixSettings,type MixTransition} from './playlistMix';
import type {Song} from './types';
import './playlist-mix.css';
export function PlaylistMix({id,title,songs,onChange}:{id:string;title:string;songs:Song[];onChange?:(settings:PlaylistMixSettings)=>void}){
 const app=useApp(),owner=app.account.user?.localId||'guest';
 const [open,setOpen]=useState(false),[settings,setSettings]=useState(()=>loadPlaylistMix(owner,id)),[pair,setPair]=useState(0),[custom,setCustom]=useState(false);
 const next=songs[pair+1],key=next?transitionKey(songs[pair].id,next.id):'',override=settings.transitions[key],value=custom&&override?override:settings;
 const supported=isAndroid;
 function update(patch:Partial<PlaylistMixSettings>){const updated={...settings,...patch};if(!savePlaylistMix(owner,id,updated)){app.toast('Could not save these mixing settings. Try again.');return;}setSettings(updated);onChange?.(updated);}
 function transition(patch:Partial<MixTransition>){if(custom&&key)update({transitions:{...settings.transitions,[key]:{seconds:value.seconds,style:value.style,...patch}}});else update(patch);}
 function preview(){const mixed=applyPlaylistMix(songs,id,{...settings,enabled:true});app.playback.setRepeat('off');void app.playback.play(mixed[pair],mixed,title,Math.max(0,mixed[pair].durationMs-(value.seconds+3)*1000));setOpen(false);}
 return <><button className="secondary-button playlist-mix-entry" aria-pressed={settings.enabled} onClick={()=>setOpen(true)}><Icon name="equalizer" size={18}/>{settings.enabled?'Mix on':'Mix'}</button>{open&&<Sheet title="Playlist mixing" onClose={()=>setOpen(false)} className="playlist-mix-sheet">
  <p className="muted">{title}</p>{!supported&&<p role="status">Audio mixing is available in the Android app.</p>}
  <label className="switch-row"><span>Mix this playlist</span><input type="checkbox" role="switch" checked={settings.enabled} disabled={!supported||songs.length<2} onChange={event=>update({enabled:event.target.checked})}/></label>
  <p className="mix-note">Saved on this device. Applied when you start the playlist. Streaming and completed offline songs use the same transitions.</p>
  {songs.length<2?<p>Add at least two songs to mix this playlist.</p>:<>
   <div className="mix-scope" aria-label="Transition settings"><button aria-pressed={!custom} onClick={()=>setCustom(false)}>Whole playlist</button><button aria-pressed={custom} onClick={()=>setCustom(true)}>Between songs</button></div>
   {custom&&<div className="mix-pair-picker"><button aria-label="Previous transition" disabled={pair===0} onClick={()=>setPair(at=>at-1)}><Icon name="back"/></button><div className="mix-pair"><Cover song={songs[pair]}/><span><strong>{songs[pair]?.title}</strong><small>into {next?.title}</small></span><Cover song={next}/></div><button aria-label="Next transition" disabled={pair>=songs.length-2} onClick={()=>setPair(at=>at+1)}><Icon name="chevron_right"/></button></div>}
   <label className="mix-duration">Overlap <strong>{value.seconds===0?'No overlap':value.seconds+' seconds'}</strong><input type="range" min="0" max="20" step="1" value={value.seconds} disabled={!supported} onChange={event=>transition({seconds:Number(event.target.value)})}/></label>
   <div className="mix-styles">{MIX_STYLES.map(style=><button key={style.id} disabled={!supported} aria-pressed={value.style===style.id} onClick={()=>transition({style:style.id})}><strong>{style.name}</strong><small>{style.description}</small></button>)}</div>
   {custom&&override&&<button className="text-button" onClick={()=>{const transitions={...settings.transitions};delete transitions[key];update({transitions});}}>Use playlist default for this pair</button>}
   <button className="primary-button" disabled={!supported||!app.online&&!songs[pair]?.offline} onClick={preview}><Icon name="play" size={18}/>Play this transition</button>
   <p className="mix-note">Starts near the end of {songs[pair]?.title}, then continues your playlist. If the next song is still preparing, playback continues without forcing an overlap. Pair settings apply when those two songs play together.</p>
  </>}
 </Sheet>}</>;
}

import {useState} from 'react';
import {loadSaved,save} from './library';
import {defaultDjMix,djProfiles,normalizeDjMix,type DjMixSettings,type DjMixProfile} from './djMixSettings';
import type {MixStyle} from './types';
export function DjMixControls({owner,settings,seconds,curve,onChange,onProfile}:{owner:string;settings:DjMixSettings;seconds:number;curve:MixStyle;onChange:(s:DjMixSettings)=>void;onProfile:(p:DjMixProfile)=>void}){
 const [custom,setCustom]=useState<DjMixProfile[]>(()=>loadSaved('dj-mix-profiles:'+owner,[])),[name,setName]=useState(''),[saving,setSaving]=useState(false),[error,setError]=useState('');
 function store(){if(!name.trim())return;const entry:DjMixProfile={id:crypto.randomUUID(),name:name.trim().slice(0,40),seconds,curve,settings:normalizeDjMix(settings)};const next=[entry,...custom].slice(0,8);if(!save('dj-mix-profiles:'+owner,next)){setError('Could not save the profile. Try again.');return;}setCustom(next);setName('');setSaving(false);setError('');}
 const selected=(p:DjMixProfile)=>p.seconds===seconds&&p.curve===curve&&JSON.stringify(normalizeDjMix(p.settings))===JSON.stringify(normalizeDjMix(settings));
 return <div className="dj-mix-controls"><h3>Mixing profile</h3><div className="dj-options">{[...djProfiles,...custom].map(p=><button key={p.id} aria-pressed={selected(p)} onClick={()=>onProfile({...p,settings:normalizeDjMix(p.settings)})}>{p.name}</button>)}</div>
  <button className="text-button" onClick={()=>setSaving(v=>!v)}>Save current settings as a profile</button>{saving&&<form className="dj-profile-form" onSubmit={e=>{e.preventDefault();store();}}><label htmlFor="dj-profile-name">Profile name</label><input id="dj-profile-name" maxLength={40} value={name} onChange={e=>setName(e.target.value)} autoComplete="off"/><button className="secondary-button" disabled={!name.trim()}>Save profile</button>{error&&<p role="alert">{error}</p>}</form>}
  <h3>Sound and transitions</h3>{([
   ['tempo','Match tempo','Preserves the singer’s pitch; uses reliable beat measurements.'],
   ['phrase','Align musical bars','Uses a detected strong beat to time the handover.'],
   ['bass','Bass handover','Makes room for the incoming bass and kick.'],
   ['level','Consistent volume','Reduces loudness jumps and protects overlap headroom.'],
   ['harmonic','Compatible keys','Prefers compatible measured keys within your DJ queue.'],
   ['vocal','Protect vocals','Uses timed lyrics to reduce overlapping sung lines.'],
  ] as const).map(([key,label,description])=><label className="switch-row" key={key}><span><strong>{label}</strong><small>{description}</small></span><input type="checkbox" role="switch" checked={settings[key]} onChange={e=>onChange({...settings,[key]:e.target.checked})}/></label>)}
  {settings.tempo&&<><h3>Maximum tempo adjustment</h3><div className="dj-options">{[.04,.06,.08].map(limit=><button key={limit} aria-pressed={settings.limit===limit} onClick={()=>onChange({...settings,limit})}>±{Math.round(limit*100)}%</button>)}</div></>}
  <h3>Session direction</h3><div className="dj-options">{([['hold','Stay here'],['build','Build energy'],['wind-down','Wind down']] as const).map(([journey,label])=><button key={journey} aria-pressed={settings.journey===journey} onClick={()=>onChange({...settings,journey})}>{label}</button>)}</div>
  <button className="text-button" onClick={()=>onChange({...defaultDjMix})}>Reset mixing preferences</button>
 </div>;
}

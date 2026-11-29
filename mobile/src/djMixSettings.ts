import type {MixStyle,Song} from './types';
export type DjTalk='quiet'|'occasional'|'more';
export type DjJourney='hold'|'build'|'wind-down';
export interface DjMixSettings {tempo:boolean;phrase:boolean;bass:boolean;level:boolean;harmonic:boolean;vocal:boolean;limit:number;talk:DjTalk;journey:DjJourney}
export interface DjMixProfile {id:string;name:string;seconds:number;curve:MixStyle;settings:DjMixSettings}
export const defaultDjMix:DjMixSettings={tempo:true,phrase:true,bass:true,level:true,harmonic:true,vocal:true,limit:.08,talk:'occasional',journey:'hold'};
export function normalizeDjMix(value:Partial<DjMixSettings>|null|undefined):DjMixSettings{
 const next={...defaultDjMix,...value};for(const key of ['tempo','phrase','bass','level','harmonic','vocal'] as const)next[key]=typeof next[key]==='boolean'?next[key]:defaultDjMix[key];
 next.limit=Number.isFinite(next.limit)?Math.max(.02,Math.min(.1,next.limit)):.08;
 if(!['quiet','occasional','more'].includes(next.talk))next.talk='occasional';if(!['hold','build','wind-down'].includes(next.journey))next.journey='hold';return next;
}
export const djProfiles:DjMixProfile[]=[
 {id:'gentle',name:'Gentle',seconds:4,curve:'linear',settings:{...defaultDjMix,limit:.04,talk:'quiet'}},
 {id:'flow',name:'Flow',seconds:8,curve:'smooth',settings:{...defaultDjMix}},
 {id:'extended',name:'Extended',seconds:16,curve:'smooth',settings:{...defaultDjMix,limit:.06}},
];
export const talkInterval=(talk:DjTalk)=>talk==='quiet'?0:talk==='more'?2:4;
export function mixSongOptions(s:DjMixSettings):Partial<Song>{return {djAutoTempo:s.tempo,djPhrase:s.phrase,djBass:s.bass,djLevel:s.level,djHarmonic:s.harmonic,djVocalSafe:s.vocal,djTempoLimit:s.limit,djTalkEvery:talkInterval(s.talk),djJourney:s.journey};}
export function conciseDjIntro(text:string):string{const clean=text.replace(/\s+/g,' ').trim();if(clean.length<=180)return clean;const sentence=clean.slice(0,180).match(/^.*[.!?](?:\s|$)/)?.[0];return sentence?.trim()||clean.slice(0,177).replace(/\s+\S*$/,'')+'.';}
export function lyricVocalWindows(lrc:string,durationMs:number):number[][]{
 const lines=lrc.split('\n').flatMap(line=>{const lyric=line.replace(/\[\d+:\d+(?:\.\d+)?\]/g,'').trim();if(!lyric||/^\[(?:instrumental|music)\]$/i.test(lyric))return [];return [...line.matchAll(/\[(\d+):(\d+(?:\.\d+)?)\]/g)].map(m=>Math.round((Number(m[1])*60+Number(m[2]))*1000));}).sort((a,b)=>a-b);
 return [...new Set(lines)].slice(0,150).map((at,i,all)=>[at,Math.min(durationMs||Infinity,at+6000,all[i+1]??at+5000)]).filter(([a,b])=>b>a);
}

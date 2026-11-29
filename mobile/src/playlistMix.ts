import {loadSaved,save} from './library';
import {withoutDjSession} from './djSession';
import type {MixStyle,Song} from './types';
export interface MixTransition {seconds:number;style:MixStyle}
export interface PlaylistMixSettings extends MixTransition {enabled:boolean;transitions:Record<string,MixTransition>}
export const MIX_STYLES:Array<{id:MixStyle;name:string;description:string}>=[
 {id:'smooth',name:'Smooth',description:'Equal-power overlap keeps the blend full.'},
 {id:'linear',name:'Gentle',description:'Both volumes change evenly for a softer centre.'},
 {id:'rise',name:'Rise',description:'The next song enters softly, then opens up.'},
 {id:'dip',name:'Dip',description:'The outgoing song recedes before the next rises.'},
];
export const mixSeconds=(value:unknown)=>typeof value==='number'&&Number.isFinite(value)?Math.max(0,Math.min(20,value)):4;
export const mixStyle=(value:unknown):MixStyle=>MIX_STYLES.some(style=>style.id===value)?value as MixStyle:'smooth';
export const transitionKey=(from:string,to:string)=>JSON.stringify([from,to]);
export function cleanMix(value:Partial<PlaylistMixSettings>|null|undefined):PlaylistMixSettings{
 const transitions:Record<string,MixTransition>={};
 if(value?.transitions&&typeof value.transitions==='object')for(const [key,entry] of Object.entries(value.transitions).slice(0,1000))if(entry&&typeof entry==='object')transitions[key]={seconds:mixSeconds(entry.seconds),style:mixStyle(entry.style)};
 return {enabled:value?.enabled===true,seconds:mixSeconds(value?.seconds),style:mixStyle(value?.style),transitions};
}
const storageKey=(owner:string,id:string)=>'playlist-mix-v1:'+owner+':'+id;
export const loadPlaylistMix=(owner:string,id:string)=>cleanMix(loadSaved<PlaylistMixSettings|null>(storageKey(owner,id),null));
export const savePlaylistMix=(owner:string,id:string,value:PlaylistMixSettings)=>save(storageKey(owner,id),cleanMix(value));
export function withoutPlaylistMix(song:Song):Song{const {mixSession,mixSeconds,mixStyle,mixNextId,mixNextSeconds,mixNextStyle,...plain}=song;return plain;}
export function applyPlaylistMix(songs:Song[],id:string,settings:PlaylistMixSettings):Song[]{
 return songs.map((source,index)=>{const song=withoutPlaylistMix(withoutDjSession(source));if(!settings.enabled)return song;
  const next=songs[index+1],override=next?settings.transitions[transitionKey(song.id,next.id)]:undefined;
  return {...song,mixSession:id,mixSeconds:settings.seconds,mixStyle:settings.style,...override&&{mixNextId:next.id,mixNextSeconds:override.seconds,mixNextStyle:override.style}};
 });
}

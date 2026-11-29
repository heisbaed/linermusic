import type {Song} from './types';
export function djEdition(owner:string,request:string):number{
 const key='cine:dj-edition:'+owner+':'+request.toLowerCase().trim().replace(/\s+/g,' ').slice(0,240);
 try{const previous=Number(localStorage.getItem(key)||0),next=Number.isFinite(previous)?previous+1:1;localStorage.setItem(key,String(next));return next;}catch{return Date.now();}
}
export function variedDjPool(ranked:Song[],served:Pick<Song,'id'>[],edition:number,limit=40):Song[]{
 let state=(edition*2654435761)>>>0;const random=()=>{state^=state<<13;state^=state>>>17;state^=state<<5;return ((state>>>0)+1)/4294967297;};
 const seen=new Map(served.map((s,i)=>[s.id,i])),ids=new Set<string>();
 return ranked.filter(s=>!ids.has(s.id)&&!!ids.add(s.id)).map((song,index)=>({song,exposed:seen.has(song.id),age:seen.get(song.id)??Infinity,tie:Math.pow(random(),1/(.5+(ranked.length-index)/Math.max(1,ranked.length)))}))
  .sort((a,b)=>Number(a.exposed)-Number(b.exposed)||(a.exposed?b.age-a.age:0)||b.tie-a.tie).slice(0,limit).map(row=>row.song);
}

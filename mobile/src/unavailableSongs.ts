import {loadSaved,save} from './library';
interface Unavailable {id:string;until:number}
export function unavailableSongs(owner:string,now=Date.now()):Set<string>{
 return new Set(loadSaved<Unavailable[]>('unavailable-songs:'+owner,[]).filter(s=>s&&typeof s.id==='string'&&Number.isFinite(s.until)&&s.until>now).map(s=>s.id));
}
export function rememberUnavailable(owner:string,id:string,now=Date.now()){
 if(!owner||!/[a-zA-Z0-9_-]{11}/.test(id)||id.length!==11)return;
 const old=loadSaved<Unavailable[]>('unavailable-songs:'+owner,[]).filter(s=>s&&s.id!==id&&s.until>now);
 save('unavailable-songs:'+owner,[{id,until:now+3600000},...old].slice(0,60));
}

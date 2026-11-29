import {loadSaved,save} from './library';
import {recordingTitle,searchText} from './catalogQuality';
import type {Song} from './types';
export interface MoodPick{title:string;artist:string;emotion:string;energy:'low'|'medium'|'high';fit:'strong'|'weak';reason:string}
const sadEmotions=new Set(['heartbreak','grief','melancholy','loneliness','regret']);
export function fitsDjMood(pick:MoodPick,mood:string):boolean{
 if(pick.fit!=='strong'||!pick.title.trim()||!pick.artist.trim())return false;
 if(mood==='sad')return sadEmotions.has(pick.emotion)&&pick.energy==='low';
 if(['chill','sleep','focus'].includes(mood))return pick.energy==='low'&&!['anger','celebration','party'].includes(pick.emotion);
 if(['workout','energize','party'].includes(mood))return pick.energy==='high'&&!sadEmotions.has(pick.emotion);
 if(mood==='romance')return pick.emotion==='romance'&&pick.energy!=='high';
 if(mood==='feel good')return ['joy','hope','celebration'].includes(pick.emotion);
 if(mood==='anger')return pick.emotion==='anger';
 return true;
}
const key=(owner:string,mood:string,genre:string)=>'dj-mood-feedback-v1:'+owner+':'+searchText(mood+' '+genre);
export const moodIdentity=(song:Pick<Song,'title'|'artist'>)=>recordingTitle(song.title)+':'+searchText(song.artist.replace(/\s*-\s*Topic$/i,'').split(/,|\s+(?:ft|feat)\.?\s+/i)[0]);
export const rejectedDjMood=(owner:string,mood:string,genre='')=>loadSaved<Array<Pick<Song,'id'|'title'|'artist'>>>(key(owner,mood,genre),[]);
export function rejectDjMood(owner:string,song:Song){if(!song.djMood)return false;const old=rejectedDjMood(owner,song.djMood,song.djGenre);return save(key(owner,song.djMood,song.djGenre||''),[{id:song.id,title:song.title,artist:song.artist},...old.filter(item=>item.id!==song.id)].slice(0,200));}

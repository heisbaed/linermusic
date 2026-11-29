import {describe,it,expect} from 'vitest';
import {defaultDjMix,normalizeDjMix,lyricVocalWindows} from './djMixSettings';
import {djSessionSongs,djContinuation,withoutDjSession} from './djSession';
const set={songs:Array.from({length:9},(_,i)=>({id:String(i),title:'Song',artist:'Artist',durationMs:180000})),intro:'A short introduction.',reason:'',request:'Afrobeats',ai:false,createdAt:1};
describe('DJ mixing preferences and narration boundaries',()=>{
 it('continues commentary at absolute session positions rather than every new batch',()=>{const initial=djSessionSongs(set,true,true,'s');const continuation=djContinuation(set.songs,initial[6],true);expect(continuation.filter(s=>s.djIntro).map(s=>s.djIndex)).toEqual([8,12]);});
 it('quiet speaks only at the beginning; more talk speaks every two songs',()=>{expect(djSessionSongs(set,true,true,'s',4,'smooth',1,{...defaultDjMix,talk:'quiet'}).filter(s=>s.djIntro)).toHaveLength(1);expect(djSessionSongs(set,true,true,'s',4,'smooth',1,{...defaultDjMix,talk:'more'}).filter(s=>s.djIntro)).toHaveLength(5);});
 it('removes tempo, narration and deck state when leaving a DJ session',()=>{const [song]=djSessionSongs(set,true,true,'s');const plain=withoutDjSession({...song,djDeck:1,djVocalWindows:[[0,5000]]});expect(Object.keys(plain).some(k=>k.startsWith('dj'))).toBe(false);});
 it('uses timed lyrics only and leaves long gaps outside vocal windows',()=>{expect(lyricVocalWindows('[00:10.00]One line\n[00:25.00]Another line',60000)).toEqual([[10000,16000],[25000,30000]]);expect(lyricVocalWindows('Untimed words',60000)).toEqual([]);});
 it('bounds malformed settings and tempo limits',()=>expect(normalizeDjMix({limit:Infinity,tempo:'yes' as never,talk:'bad' as never})).toMatchObject({limit:.08,tempo:true,talk:'occasional'}));
});

import {describe,it,expect,vi,beforeEach} from 'vitest';
import {fitsDjMood,rejectDjMood,rejectedDjMood,type MoodPick} from './djMood';
import {matchesMoodRecording} from './djSemantic';
import {withoutDjSession,djContinuation} from './djSession';
const pick:MoodPick={title:'Quiet loss',artist:'Artist',emotion:'heartbreak',energy:'low',fit:'strong',reason:'Subdued delivery and a melancholy arrangement.'};
const song={id:'one',title:'Quiet loss',artist:'Artist',durationMs:180000};
beforeEach(()=>{const entries=new Map<string,string>();vi.stubGlobal('localStorage',{getItem:(key:string)=>entries.get(key)||null,setItem:(key:string,value:string)=>entries.set(key,value)});});
describe('DJ mood quality boundaries',()=>{
 it('rejects party and romantic songs even when a model labels their fit strong',()=>{
  expect(fitsDjMood(pick,'sad')).toBe(true);
  expect(fitsDjMood({...pick,emotion:'party',energy:'high'},'sad')).toBe(false);
  expect(fitsDjMood({...pick,emotion:'romance'},'sad')).toBe(false);
  expect(fitsDjMood({...pick,energy:'medium'},'sad')).toBe(false);
  expect(fitsDjMood({...pick,fit:'weak'},'sad')).toBe(false);
 });
 it('requires both exact recording and artist rather than a title-keyword match',()=>{
  const track={id:'actual',title:'Quiet loss (Official Video)',durationMs:180000,artists:[{id:'UC_artist',name:'Artist'}],musicVideoType:'MUSIC_VIDEO_TYPE_OMV'};
  expect(matchesMoodRecording(track,pick)).toBe(true);
  expect(matchesMoodRecording({...track,title:'Quiet loss party compilation'},pick)).toBe(false);
  expect(matchesMoodRecording({...track,artists:[{id:'UC_other',name:'Different Artist'}]},pick)).toBe(false);
 });
 it('remembers a mood rejection without banning that artist from other moods',()=>{
  rejectDjMood('owner',{...song,djMood:'sad',djGenre:'Afrobeats'});
  expect(rejectedDjMood('owner','sad','Afrobeats').map(s=>s.id)).toEqual(['one']);
  expect(rejectedDjMood('owner','party','Afrobeats')).toEqual([]);
  expect(rejectedDjMood('other','sad','Afrobeats')).toEqual([]);
 });
 it('keeps mood constraints on continuation and clears hosted state for ordinary playback',()=>{
  const hosted={...song,djSession:'session',djMood:'sad',djGenre:'Afrobeats',djRequest:'sad Afrobeats',djCrossfadeSeconds:4};
  expect(djContinuation([{...song,id:'two'}],hosted,true)[0]).toMatchObject({djSession:'session',djMood:'sad',djRequest:'sad Afrobeats'});
  expect(withoutDjSession(hosted)).toEqual(song);
 });
});

import {describe,it,expect} from 'vitest';
import {djIntent} from './djIntent';
import {djSessionSongs} from './djSession';
import {isRecommendedRecording} from './catalogQuality';
import type {DjSet} from './djEngine';
describe('hosted DJ boundaries',()=>{
 it('treats discovery as a preference and moods as category requests',()=>{
  expect(djIntent('Amapiano discoveries')).toMatchObject({query:'Amapiano',category:'Amapiano',broad:true});
  expect(djIntent('play some chill music')).toMatchObject({category:'chill',broad:true});
  expect(djIntent('Alikiba and similar artists')).toMatchObject({query:'Alikiba',broad:false});
  expect(djIntent('gospel by Mercy Chinwo')).toMatchObject({broad:false,query:'Mercy Chinwo'});
  expect(djIntent('heartbreak songs')).toMatchObject({category:'sad',broad:true});
  expect(djIntent('not sad, happy music')).toMatchObject({category:'feel good'});
  expect(djIntent('more like this')).toMatchObject({relative:true});
 });
 it('keeps session metadata on every song and speaks at four-song boundaries',()=>{
  const set:DjSet={songs:Array.from({length:9},(_,i)=>({id:'song'+i,title:'Song '+i,artist:'Artist',durationMs:180000})),intro:'Your first song.',reason:'Afrobeats',request:'Afrobeats',ai:false,createdAt:1,language:'en'};
  const songs=djSessionSongs(set,true,true,'session');
  expect(songs.filter(song=>song.djIntro).map(song=>song.id)).toEqual(['song0','song4','song8']);
  expect(songs.every(song=>song.djSession==='session')).toBe(true);
  expect(songs.every(song=>song.djCrossfadeSeconds===4)).toBe(true);
  expect(djSessionSongs(set,true,true,'session',0).every(song=>song.djCrossfadeSeconds===0)).toBe(true);
  expect(djSessionSongs(set,true,false,'session').filter(song=>song.djIntro)).toHaveLength(1);
  expect(djSessionSongs(set,false,true,'session').some(song=>song.djIntro)).toBe(false);
 });
 it('requires individual music with an actual artist for automatic sets',()=>{
  const track={id:'song',title:'Song',durationMs:180000,artists:[{id:'UC_artist',name:'Artist'}],musicVideoType:'MUSIC_VIDEO_TYPE_ATV'};
  expect(isRecommendedRecording(track)).toBe(true);
  expect(isRecommendedRecording({...track,durationMs:3600000,title:'Discovery DJ Mix'})).toBe(false);
  expect(isRecommendedRecording({...track,artists:[{id:'UC_uploader',name:'Uploader',kind:'uploader'}]})).toBe(false);
 });
});

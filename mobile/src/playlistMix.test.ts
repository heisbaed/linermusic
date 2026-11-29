import {beforeEach,describe,expect,it,vi} from 'vitest';
import {applyPlaylistMix,cleanMix,loadPlaylistMix,savePlaylistMix,transitionKey} from './playlistMix';
const songs=[{id:'a',title:'A',artist:'Artist',durationMs:180000,djSession:'old DJ',djIntro:'Old speech'},{id:'b',title:'B',artist:'Artist',durationMs:180000},{id:'c',title:'C',artist:'Artist',durationMs:180000}];
beforeEach(()=>{const data=new Map<string,string>();vi.stubGlobal('localStorage',{getItem:(key:string)=>data.get(key)||null,setItem:(key:string,value:string)=>data.set(key,value)});});
describe('playlist audio mixing settings',()=>{
 it('keeps individual transition overrides tied to an exact recording pair',()=>{
  const settings=cleanMix({enabled:true,seconds:8,style:'smooth',transitions:{[transitionKey('a','b')]:{seconds:16,style:'rise'}}});
  const mixed=applyPlaylistMix(songs,'playlist',settings);
  expect(mixed[0]).toMatchObject({mixSession:'playlist',mixSeconds:8,mixNextId:'b',mixNextSeconds:16,mixNextStyle:'rise'});
  expect(mixed[0].djSession).toBeUndefined();
  expect(applyPlaylistMix([songs[0],songs[2],songs[1]],'playlist',settings)[0].mixNextId).toBeUndefined();
 });
 it('does not leave mixing metadata on a disabled playlist',()=>{
  const enabled=applyPlaylistMix(songs,'playlist',cleanMix({enabled:true}));
  expect(applyPlaylistMix(enabled,'playlist',cleanMix({enabled:false}))[0]).toEqual({id:'a',title:'A',artist:'Artist',durationMs:180000});
 });
 it('persists settings separately for each account and playlist',()=>{
  savePlaylistMix('owner','one',cleanMix({enabled:true,seconds:20,style:'dip'}));
  expect(loadPlaylistMix('owner','one')).toMatchObject({enabled:true,seconds:20,style:'dip'});
  expect(loadPlaylistMix('other','one').enabled).toBe(false);
  expect(loadPlaylistMix('owner','two').enabled).toBe(false);
 });
 it('bounds untrusted saved durations and styles',()=>{
  expect(cleanMix({seconds:Infinity,style:'bad' as never})).toMatchObject({seconds:4,style:'smooth'});
  expect(cleanMix({seconds:90}).seconds).toBe(20);
  expect(cleanMix({seconds:-1}).seconds).toBe(0);
 });
});

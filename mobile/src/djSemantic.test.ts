import {beforeEach,describe,expect,it,vi} from 'vitest';
import {createSemanticDjSet} from './djSemantic';
import {recommendDjMood,reviewDjMood} from './djAi';
import {searchRaw} from '@/shared/media/innertube/innertubeSearch';
import {searchArtistVideos} from '@/shared/media/innertube/innertubeVideoSearch';
import {djIntent} from './djIntent';
vi.mock('./djAi',()=>({recommendDjMood:vi.fn(),reviewDjMood:vi.fn()}));
vi.mock('@/shared/media/innertube/innertubeSearch',()=>({searchRaw:vi.fn()}));
vi.mock('@/shared/media/innertube/innertubeVideoSearch',()=>({searchArtistVideos:vi.fn()}));
const names=['First','Second','Third','Fourth'];
const picks=names.map(title=>({title,artist:'Known Artist',emotion:'heartbreak',energy:'low' as const,fit:'strong' as const,reason:'Subdued and regretful.'}));
const input=()=>({request:'sad Afrobeats',language:'en' as const,mode:'balanced' as const,ai:true,owner:'test',favorites:[],recent:[],hidden:{songs:[],artists:[]},signal:new AbortController().signal,progress:()=>{}});
beforeEach(()=>{
 vi.clearAllMocks();vi.stubGlobal('localStorage',{getItem:()=>null,setItem:()=>{}});
 vi.mocked(recommendDjMood).mockResolvedValue({songs:picks,leadIn:'Keeping things subdued.'});
 vi.mocked(searchRaw).mockImplementation(async query=>{const title=names.find(name=>query.startsWith(name))!;return [{type:'track',id:title,title,artists:[{id:'UC_known',name:'Known Artist'}],durationMs:180000,musicVideoType:'MUSIC_VIDEO_TYPE_ATV'}];});
 vi.mocked(searchArtistVideos).mockResolvedValue([]);
 vi.mocked(reviewDjMood).mockResolvedValue(Object.fromEntries(picks.map(pick=>[pick.title,pick])));
});
describe('DJ resolved-recording review',()=>{
 it('removes an upbeat romantic track even when the first proposal called it sad',async()=>{
  vi.mocked(reviewDjMood).mockResolvedValue({...Object.fromEntries(picks.map(pick=>[pick.title,pick])),Fourth:{...picks[3],emotion:'romance',energy:'high'}});
  const result=await createSemanticDjSet(input(),djIntent('sad Afrobeats'));
  expect(result.songs.map(song=>song.id)).toEqual(['First','Second','Third']);
  expect(result.moodEvidence?.Fourth).toBeUndefined();
 });
 it('keeps existing music rather than filling a rejected set with genre radio',async()=>{
  vi.mocked(reviewDjMood).mockResolvedValue({});
  await expect(createSemanticDjSet(input(),djIntent('sad Afrobeats'))).rejects.toThrow('current music is unchanged');
 });
 it('does not accept a real title uploaded by a different artist',async()=>{
  vi.mocked(searchRaw).mockResolvedValue([{type:'track',id:'wrong',title:'First',artists:[{id:'UC_other',name:'Other'}],durationMs:180000,musicVideoType:'MUSIC_VIDEO_TYPE_ATV'}]);
  await expect(createSemanticDjSet(input(),djIntent('sad Afrobeats'))).rejects.toThrow('original recordings');
  expect(reviewDjMood).not.toHaveBeenCalled();
 });
 it('does not return a reviewed set after the request has been cancelled',async()=>{
  const controller=new AbortController();
  vi.mocked(reviewDjMood).mockImplementation(async()=>{controller.abort();return Object.fromEntries(picks.map(pick=>[pick.title,pick]));});
  await expect(createSemanticDjSet({...input(),signal:controller.signal},djIntent('sad Afrobeats'))).rejects.toMatchObject({name:'AbortError'});
 });
});

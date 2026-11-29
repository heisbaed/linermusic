import {beforeEach,describe,it,expect,vi} from 'vitest';
import {createDjSet} from './djEngine';
import {editorialCollections} from './editorialCollections';
import {searchMusicCatalog} from './musicSearch';
import {innertubeCatalog} from '@/shared/media/innertube/innertubeCatalog';
vi.mock('./editorialCollections',()=>({editorialCollections:vi.fn(),isEditorialCollection:()=>true}));
vi.mock('./musicSearch',()=>({searchMusicCatalog:vi.fn()}));
vi.mock('@/shared/media/innertube/innertubeCatalog',()=>({innertubeCatalog:{getPlaylist:vi.fn(),getRadio:vi.fn()}}));
const track=(id:string,title:string)=>({id,title,artists:[{id:'UC_'+id,name:'Artist '+id}],durationMs:180000,musicVideoType:'MUSIC_VIDEO_TYPE_ATV'});
const radio=[track('one','Unrelated title one'),track('two','Unrelated title two'),track('three','Unrelated title three')];
const input=(request:string)=>({request,language:'en' as const,mode:'balanced' as const,ai:false,owner:'test',favorites:[],recent:[],hidden:{songs:[],artists:[]},signal:new AbortController().signal,progress:()=>{}});
beforeEach(()=>{vi.clearAllMocks();vi.stubGlobal('localStorage',{getItem:()=>null,setItem:()=>{}});vi.mocked(editorialCollections).mockResolvedValue([{type:'playlist',id:'RDCL_sad',title:'Heartbreak & healing'}]);vi.mocked(innertubeCatalog.getPlaylist).mockResolvedValue({id:'RDCL_sad',type:'playlist',title:'Heartbreak & healing',tracks:radio});vi.mocked(innertubeCatalog.getRadio).mockResolvedValue({items:radio});});
describe('music request meaning and related playback',()=>{
 it('retrieves the sad mood, not songs whose titles contain heartbreak',async()=>{
  const result=await createDjSet(input('heartbreak songs'));
  expect(editorialCollections).toHaveBeenCalledWith('sad',expect.anything(),100);expect(searchMusicCatalog).not.toHaveBeenCalled();expect(result.songs.map(song=>song.id)).toEqual(['one','two','three']);
 });
 it('uses one identified song as the radio seed and rejects keyword-search decoys',async()=>{
  vi.mocked(searchMusicCatalog).mockResolvedValue([{...track('seed','Moon'),type:'track'},{...track('decoy','Moon'),type:'track'}]);
  const result=await createDjSet(input('Moon by Artist seed'));
  expect(innertubeCatalog.getRadio).toHaveBeenCalledWith('seed',expect.anything());expect(result.songs.some(song=>song.id==='decoy')).toBe(false);expect(result.songs.some(song=>song.id==='two')).toBe(true);
 });
 it('uses the current recording for more-like-this without a text search',async()=>{
  await createDjSet({...input('more like this'),seed:{id:'current',title:'Current',artist:'Actual Artist',durationMs:180000}});
  expect(searchMusicCatalog).not.toHaveBeenCalled();expect(innertubeCatalog.getRadio).toHaveBeenCalledWith('current',expect.anything());
 });
 it('does not pretend a generic genre set matches an unavailable mood combination',async()=>{
  await expect(createDjSet(input('sad Afrobeats'))).rejects.toThrow('Enable AI selection');
 });
});

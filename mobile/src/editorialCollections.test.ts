import {beforeEach,describe,expect,it,vi} from 'vitest';
import {postInnertube} from '@/shared/media/innertube/innertubeClient';
vi.mock('@/shared/media/innertube/innertubeClient',()=>({postInnertube:vi.fn()}));
const endpoint=(id:string)=>({browseEndpoint:{browseId:id}});
const item=(id:string,title:string)=>({musicTwoRowItemRenderer:{title:{runs:[{text:title,navigationEndpoint:endpoint(id)}]},subtitle:{runs:[{text:'Actual artists'}]},thumbnailRenderer:{musicThumbnailRenderer:{thumbnail:{thumbnails:[{url:'https://lh3.googleusercontent.com/art',width:400,height:400}]}}}}});
const directory={musicNavigationButtonRenderer:{buttonText:{runs:[{text:'African'}]},clickCommand:{browseEndpoint:{browseId:'category',params:'african'}}}};
beforeEach(()=>{vi.resetModules();vi.mocked(postInnertube).mockReset();vi.stubGlobal('localStorage',{getItem:()=>null,setItem:()=>{}});});
describe('automatic genre collections',()=>{
 it('uses curated category endpoints and rejects community SEO playlists',async()=>{
  vi.mocked(postInnertube).mockResolvedValueOnce(directory).mockResolvedValueOnce({items:[item('VLPLcommunity','Afrobeats Now'),item('VLRDCLold','Afrobeats Hits 2023'),item('VLRDCLparty','Afrobeats Party'),item('VLRDCLnow','Afrobeats Now'),item('VLRDCLedit','Afrobeats Speed Up'),item('VLRDCLother','Amapiano Essence')]});
  const {editorialCollections}=await import('./editorialCollections');
  const result=await editorialCollections('Afrobeats',new AbortController().signal);
  expect(result.map(row=>row.id)).toEqual(['RDCLnow','RDCLparty','RDCLold']);
  expect(result[0].cover?.url).toContain('googleusercontent');
  expect(postInnertube).toHaveBeenNthCalledWith(2,'browse',{browseId:'category',params:'african'},expect.objectContaining({signal:expect.anything()}));
 });
 it('does not substitute Nigerian collections when Bongo Flava has no curated shelf',async()=>{
  vi.mocked(postInnertube).mockResolvedValueOnce(directory).mockResolvedValueOnce({items:[item('VLRDCLnow','Afrobeats Now')]});
  const {editorialCollections}=await import('./editorialCollections');
  expect(await editorialCollections('Bongo Flava',new AbortController().signal)).toEqual([]);
 });
 it('does not fetch for a request already cancelled',async()=>{
  const {editorialCollections}=await import('./editorialCollections');const task=new AbortController();task.abort();
  await expect(editorialCollections('Afrobeats',task.signal)).rejects.toMatchObject({name:'AbortError'});expect(postInnertube).not.toHaveBeenCalled();
 });
});

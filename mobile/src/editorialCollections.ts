import type { SearchPlaylistItem } from '@/shared/contracts';
import { postInnertube } from '@/shared/media/innertube/innertubeClient';
import { getBrowseEndpoint,getText,getRuns } from '@/shared/media/innertube/innertubeJson';
import { coverFromThumbnail } from '@/shared/media/innertube/innertubeThumbnail';
import { asRecord,collectByKey } from '@/shared/utils/json';
import { searchText } from './catalogQuality';
import { loadSaved,save } from './library';
type Category={title:string;id:string;params:string};
let categories:Promise<Category[]>|undefined;
const shelves=new Map<string,{at:number;items:SearchPlaylistItem[]}>();
export const isEditorialCollection=(item:SearchPlaylistItem)=>item.id.replace(/^VL/,'').startsWith('RDCL');
const groups:Record<string,string>={afrobeats:'african',amapiano:'african','bongo flava':'african',gospel:'christian gospel',injili:'christian gospel',christian:'christian gospel','r b':'r b soul',rnb:'r b soul',soul:'r b soul',rap:'hip hop',electronic:'dance electronic',house:'dance electronic',edm:'dance electronic',country:'country americana',folk:'folk acoustic',indie:'indie alternative',reggae:'reggae caribbean',dancehall:'reggae caribbean',bollywood:'bollywood indian',calm:'chill',relax:'chill',quiet:'chill',soft:'chill',morning:'chill',night:'chill',energetic:'energize',energy:'energize',gym:'workout'};
async function directory():Promise<Category[]>{
  const saved=loadSaved<{at:number;items:Category[]}|null>('music-category-directory-v1',null);
  if(saved&&Date.now()-saved.at<86400000)return saved.items;
  if(!categories)categories=(async()=>{
    const controller=new AbortController(),timer=setTimeout(()=>controller.abort(),5000);
    try{
      const body=await postInnertube('browse',{browseId:'FEmusic_moods_and_genres'},{signal:controller.signal});
      const items=collectByKey(body,'musicNavigationButtonRenderer').flatMap(value=>{
        const row=asRecord(value),endpoint=asRecord(asRecord(row?.clickCommand)?.browseEndpoint),title=getText(row?.buttonText);
        return title&&typeof endpoint?.browseId==='string'&&typeof endpoint.params==='string'?[{title,id:endpoint.browseId,params:endpoint.params}]:[];
      });
      if(items.length)save('music-category-directory-v1',{at:Date.now(),items});return items;
    }finally{clearTimeout(timer);categories=undefined;}
  })();return categories;
}
export async function editorialCollections(query:string,signal:AbortSignal,limit=12):Promise<SearchPlaylistItem[]>{
  if(signal.aborted)throw new DOMException('Cancelled','AbortError');
  const root=searchText(query),group=groups[root]||root;
  const entries=await directory();if(signal.aborted)throw new DOMException('Cancelled','AbortError');
  const category=entries.find(item=>searchText(item.title).replace(/ and /g,' ')===group)||entries.find(item=>searchText(item.title).includes(root));
  if(!category)return [];
  const key=category.id+':'+category.params,cached=shelves.get(key);
  let items:SearchPlaylistItem[];
  if(cached&&Date.now()-cached.at<30*60000)items=cached.items;
  else{
  const body=await postInnertube('browse',{browseId:category.id,params:category.params},{signal});
  if(signal.aborted)throw new DOMException('Cancelled','AbortError');
  items=collectByKey(body,'musicTwoRowItemRenderer').flatMap(value=>{
    const row=asRecord(value),endpoint=getBrowseEndpoint(getRuns(row?.title)[0])||getBrowseEndpoint(row),title=getText(row?.title),cover=coverFromThumbnail(row?.thumbnailRenderer??row?.thumbnail);
    const id=typeof endpoint?.browseId==='string'?endpoint.browseId:'';
    // The category page also contains a community-playlist shelf. Only the
    // platform's curated radio collections belong in automatic recommendations.
    if(!title||!cover||!id.replace(/^VL/,'').startsWith('RDCL'))return [];
    return [{type:'playlist' as const,id:id.replace(/^VL/,''),title,cover,author:getText(row?.subtitle)||undefined}];
  });
  if(items.length)shelves.set(key,{at:Date.now(),items});
  }
  items=items.filter(item=>! /\b(instrumental|karaoke|sped up|speed up|slowed|affirmations)\b/i.test(item.title)||/\b(instrumental|karaoke|sped|slowed)\b/i.test(query));
  const preferred=items.filter(item=>searchText(item.title).includes(root));
  // A narrow genre must not silently expand into a different genre merely
  // because the provider groups them on the same category page.
  const narrow=['afrobeats','amapiano','bongo flava','soul','house','dancehall','gospel'];
  const moodCategory=['chill','sad','sleep','workout','energize','feel good','romance','commute','gaming','focus','party'].includes(group);
  const selected=moodCategory?items:preferred.length?preferred:narrow.includes(root)?[]:items;
  const freshness=(title:string)=>/\bnow\b/i.test(title)?4:/\b(today|new|hotlist|fresh)\b/i.test(title)?3:/\b(19|20)\d{2}\b/.test(title)?0:2;
  return [...new Map(selected.map(item=>[item.id,item])).values()].sort((a,b)=>freshness(b.title)-freshness(a.title)).slice(0,Math.max(1,Math.min(100,limit)));
}

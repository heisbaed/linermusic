import { useEffect, useState } from 'react';
import type { SearchPlaylistItem } from '@/shared/contracts';
import { searchRaw } from '@/shared/media/innertube/innertubeSearch';
import { useApp } from './AppContext';
import { genreLabel } from './musicPreferences';
import { loadSaved, save } from './library';
import { editorialCollections,isEditorialCollection } from './editorialCollections';
type Cache={at:number;items:SearchPlaylistItem[]};
export function useHomeCollections(edition=0){
  const app=useApp(),library=app.account.library;
  const active=app.tab==='home'&&!app.activeRoute&&!app.playerVisible;
  const queries=library.taste.genres.slice(0,2).map(genreLabel);
  if(!queries.length&&library.artists[0])queries.push(library.artists[0].name);
  const key='home-collections-v3:'+app.account.user?.localId+':'+queries.join('|');
  const [result,setResult]=useState<{key:string;items:SearchPlaylistItem[]}>({key,items:loadSaved<Cache|null>(key,null)?.items||[]});
  const [loading,setLoading]=useState(false),[error,setError]=useState('');
  useEffect(()=>{
    const cached=loadSaved<Cache|null>(key,null);setResult({key,items:cached?.items||[]});setLoading(false);setError('');
    if(!app.online||!active||!queries.length)return;
    if(!edition&&cached&&Date.now()-cached.at<6*3600000)return;
    let stopped=false;const controller=new AbortController(),timer=setTimeout(()=>{controller.abort();if(!stopped){setLoading(false);setError('Could not refresh recommendations.');}},8000);setLoading(true);setError('');
    void Promise.allSettled(queries.map(async query=>{
      const curated=await editorialCollections(query,controller.signal).catch(()=>[]);
      if(curated.length)return curated;
      return (await searchRaw(query,'playlist',controller.signal)).filter(item=>item.type==='playlist'&&isEditorialCollection(item));
    })).then(replies=>{
      if(controller.signal.aborted)return;
      const items=[...new Map(replies.flatMap(reply=>reply.status==='fulfilled'?reply.value.filter((item):item is SearchPlaylistItem=>item.type==='playlist'&&!!item.cover?.url):[]).map(item=>[item.id,item])).values()].slice(0,12);
      if(!items.length)setError('No matching collections were available. Try refreshing or explore music in Search.');
      if(items.length){save(key,{at:Date.now(),items});setResult({key,items});}
    }).finally(()=>{clearTimeout(timer);if(!controller.signal.aborted)setLoading(false);});
    return()=>{stopped=true;controller.abort();clearTimeout(timer);};
  },[key,app.online,active,edition]);
  return {items:result.key===key?result.items:[],loading,error};
}

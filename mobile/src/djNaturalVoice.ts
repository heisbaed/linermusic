import {subscribe} from './native';
import type {Song} from './types';
import {loadSaved,save} from './library';
const requests=new Map<string,Promise<string>>();
export async function prepareNaturalNarration(song:Song,signal:AbortSignal):Promise<string>{
 const bridge=window.CineAndroid,voice=song.djVoiceName?.replace(/^natural:/,'');
 if(!bridge?.djNaturalKey||!bridge.djNaturalChunk||!song.djIntro||!song.djVoiceName?.startsWith('natural:')||!voice)throw new Error('Choose a natural voice in the latest Android app.');
 const key=bridge.djNaturalKey(song.djIntro,song.djLanguage||'en',voice);if(bridge.hasDjNatural?.(key))return key;
 if(Date.now()<loadSaved<number>('dj-natural-retry-at',0))throw new Error('The online voice is temporarily limited. An installed voice will handle introductions.');
 let task=requests.get(key);
 if(!task){
  if(requests.size>=(song.id==='voice-preview'?3:2))throw new Error('Another voice is preparing. Try again shortly.');
  task=(async()=>{const {generateDjSpeech}=await import('./djAi');const encoded=await generateDjSpeech(song.djIntro!,song.djLanguage||'en',voice,signal);if(signal.aborted)throw new DOMException('Cancelled','AbortError');
   await new Promise<void>((resolve,reject)=>{const timer=setTimeout(()=>{stop();reject(new Error('The voice could not be saved.'));},5000);const stop=subscribe(e=>{if(e.type!=='djNaturalCached'||e.data.key!==key)return;clearTimeout(timer);stop();e.data.ok?resolve():reject(new Error('The voice could not be saved.'));});for(let offset=0;offset<encoded.length;offset+=48000)bridge.djNaturalChunk!(key,encoded.slice(offset,offset+48000),offset+48000>=encoded.length);});return key;
  })().catch(error=>{if(typeof error?.retryAt==='number')save('dj-natural-retry-at',error.retryAt);throw error;}).finally(()=>requests.delete(key));requests.set(key,task);
 }
 return task;
}
export async function previewNaturalVoice(voice:string,language:'en'|'sw',volume:number):Promise<void>{
 const controller=new AbortController(),timeout=setTimeout(()=>controller.abort(),22000),text=language==='sw'?'Habari! Mimi ni Dj Cine. Tuchague muziki wako.':"Hey, I'm Dj Cine. Let's find your next sound.";
 try{const key=await prepareNaturalNarration({id:'voice-preview',title:'',artist:'',durationMs:0,djIntro:text,djLanguage:language,djVoiceName:voice},controller.signal);
  await new Promise<void>((resolve,reject)=>{const id=crypto.randomUUID(),timer=setTimeout(()=>{stop();reject(new Error('The voice sample timed out.'));},20000);const stop=subscribe(e=>{if(e.type!=='djSpeech'||e.data.id!==id)return;if(e.data.status==='done'){clearTimeout(timer);stop();resolve();}else if(e.data.status==='error'||e.data.status==='cancelled'){clearTimeout(timer);stop();reject(new Error(String(e.data.message||'Voice sample stopped.')));}});window.CineAndroid?.previewDjNatural?.(id,key,volume);});
 }finally{clearTimeout(timeout);controller.abort();}
}

import type {Song} from './types';
export function orderUpcoming(queue:Song[],currentId:string|undefined,ids:string[]):Song[]{
 const at=queue.findIndex(s=>s.id===currentId),prefix=queue.slice(0,Math.max(0,at+1)),upcoming=queue.slice(prefix.length),byId=new Map(upcoming.map(s=>[s.id,s])),ordered:Song[]=[];
 for(const id of ids){const song=byId.get(id);if(song){ordered.push({...song,queuePinned:true});byId.delete(id);}}
 return [...prefix,...ordered,...upcoming.filter(s=>byId.has(s.id))];
}

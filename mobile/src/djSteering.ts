import {djIntent} from './djIntent';
export type DjSteering='slower'|'energy'|'stay'|'discover';
export function steerDjRequest(request:string,action:DjSteering):string{
 const intent=djIntent(request),genre=intent.genre;
 if(action==='stay'||action==='discover')return request;
 if(action==='energy')return [request,genre,intent.mood?'more energy while keeping the same emotional mood':'energetic music'].filter(Boolean).join(' ');
 return [intent.mood==='sad'?'sad':'slow',genre,'low-energy music'].filter(Boolean).join(' ');
}

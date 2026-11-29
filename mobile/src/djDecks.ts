export interface DeckSlots{active:0|1;left?:string;right?:string}
export function nextDeckSlots(previous:DeckSlots,current?:string,next?:string,outgoing?:string):DeckSlots{
 const active=current&&current===previous.left?0:current&&current===previous.right?1:current&&previous.left&&previous.right&&current!==(previous.active===0?previous.left:previous.right)?(1-previous.active) as 0|1:previous.active;
 return active===0?{active:0,left:current,right:outgoing||next}:{active:1,left:outgoing||next,right:current};
}
export const crossfaderToIncoming=(position:number,incomingSide:0|1)=>incomingSide===1?position:1-position;

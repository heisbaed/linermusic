import {useLayoutEffect,type RefObject} from 'react';

/** Animate only a route change, never playback/progress updates or page layout. */
export function usePageMotion(root:RefObject<HTMLElement>,key:string,reduced:boolean,selector?:string){
 useLayoutEffect(()=>{
  if(reduced||document.hidden)return;
  const element=selector?root.current?.querySelector<HTMLElement>(selector):root.current;
  if(!element?.animate)return;
  const animation=element.animate([{opacity:.45,transform:'translateY(8px)'},{opacity:1,transform:'translateY(0)'}],{duration:240,easing:'cubic-bezier(.2,.8,.2,1)'});
  return()=>animation.cancel();
 },[key,reduced]);
}

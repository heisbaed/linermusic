import {useId} from 'react';
import {Cover} from './ui';
import type {Song} from './types';

/** Scalable artwork and material layers; the record never contains baked-in UI. */
export function DjRecord({song,spinning,side='left'}:{song?:Song|null;spinning:boolean;side?:'left'|'right'}){
 const key=useId().replace(/:/g,'');
 return <div className={`onyx-record onyx-record-${side}`} data-spinning={spinning} aria-hidden="true">
  <div className="onyx-platter"><div className="onyx-vinyl"><div className="onyx-grooves"/><Cover song={song} large/><i className="onyx-label-edge"/></div><div className="onyx-record-light"/><i className="onyx-spindle"/></div>
  <svg className="onyx-arm" viewBox="0 0 80 260" fill="none">
   <defs><linearGradient id={key+'metal'} x1="0" y1="0" x2="1" y2="0"><stop stopColor="#292d33"/><stop offset=".25" stopColor="#acb0b5"/><stop offset=".48" stopColor="#f0f1f3"/><stop offset=".62" stopColor="#686e77"/><stop offset="1" stopColor="#191c23"/></linearGradient><radialGradient id={key+'pivot'}><stop stopColor="#5c626d"/><stop offset=".55" stopColor="#24282e"/><stop offset=".82" stopColor="#91969e"/><stop offset="1" stopColor="#171a20"/></radialGradient></defs>
   <circle cx="51" cy="29" r="25" fill={'url(#'+key+'pivot)'} stroke="#000"/><circle cx="51" cy="29" r="15" fill="#1c2026" stroke="#8a909a" strokeWidth="1"/>
   <path d="M51 28v126c0 15-3 25-9 37l-13 24" stroke="#0008" strokeWidth="12"/>
   <path d="M51 28v126c0 15-3 25-9 37l-13 24" stroke={'url(#'+key+'metal)'} strokeWidth="8"/>
   <path d="m19 202 24 12-19 36-24-12z" fill={'url(#'+key+'metal)'} stroke="#090b0d" strokeWidth="2"/><path d="m18 211 15 7-12 23-15-7z" fill="#252930"/><path d="m6 237 13 6-5 9-13-6z" fill="#9299a3"/>
  </svg>
 </div>;
}

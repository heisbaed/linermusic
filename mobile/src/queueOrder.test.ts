import {describe,it,expect} from 'vitest';
import {orderUpcoming} from './queueOrdering';
const songs=(ids:string[])=>ids.map(id=>({id,title:id,artist:'Artist',durationMs:10000}));
describe('custom queue ordering',()=>{
 it('moves upcoming songs while preserving the playing prefix',()=>{const result=orderUpcoming(songs(['played','current','a','b','c']),'current',['c','a','b']);expect(result.map(s=>s.id)).toEqual(['played','current','c','a','b']);expect(result[1].queuePinned).toBeUndefined();expect(result.slice(2).every(s=>s.queuePinned)).toBe(true);});
 it('rebases a completed gesture after playback advances and new songs arrive',()=>expect(orderUpcoming(songs(['old','a','b','c','new']),'a',['c','a','b']).map(s=>s.id)).toEqual(['old','a','c','b','new']));
 it('ignores removed and duplicate drag identities without dropping new songs',()=>expect(orderUpcoming(songs(['playing','b','d','new']),'playing',['d','gone','d','b']).map(s=>s.id)).toEqual(['playing','d','b','new']));
});

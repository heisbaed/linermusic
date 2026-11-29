import {beforeEach,describe,it,expect,vi} from 'vitest';
import {rememberUnavailable,unavailableSongs} from './unavailableSongs';
beforeEach(()=>{const store=new Map<string,string>();vi.stubGlobal('localStorage',{getItem:(key:string)=>store.get(key)||null,setItem:(key:string,value:string)=>store.set(key,value)});});
describe('temporarily unavailable recordings',()=>{
 it('expires the exact source ID and isolates accounts',()=>{rememberUnavailable('owner','ABCDEFGHIJK',100);expect(unavailableSongs('owner',200).has('ABCDEFGHIJK')).toBe(true);expect(unavailableSongs('other',200).size).toBe(0);expect(unavailableSongs('owner',3600101).size).toBe(0);});
 it('ignores invalid IDs',()=>{rememberUnavailable('owner','not a source',100);expect(unavailableSongs('owner',200).size).toBe(0);});
});

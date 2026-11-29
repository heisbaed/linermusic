import {describe,it,expect} from 'vitest';
import {variedDjPool} from './djVariety';
const songs=Array.from({length:48},(_,i)=>({id:String(i),title:'Song '+i,artist:'Artist',durationMs:180000}));
describe('repeated DJ requests',()=>{
 it('rotates eligible candidates across editions while retaining only real supplied recordings',()=>{const a=variedDjPool(songs,[],1).slice(0,16),b=variedDjPool(songs,a,2).slice(0,16);expect(b.some(s=>a.some(p=>p.id===s.id))).toBe(false);expect(b.every(s=>songs.includes(s))).toBe(true);});
 it('uses older exposure before the immediately previous set when the pool is exhausted',()=>{const recent=songs.slice(0,16),older=songs.slice(16,32),pool=variedDjPool([...recent,...older],[...recent,...older],3,16);expect(pool.map(s=>s.id)).toEqual([...older].reverse().map(s=>s.id));});
 it('keeps small catalogs playable without duplicating candidates',()=>expect(variedDjPool([songs[0],songs[0],songs[1]],songs,2).map(s=>s.id).sort()).toEqual(['0','1']));
});

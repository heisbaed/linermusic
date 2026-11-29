import {describe,expect,it} from 'vitest';
import {parseTvLink,tvLink} from '@/shared/tvSession';
const link={id:'0123456789abcdef0123456789abcdef',mode:'link' as const};
describe('Lab TV approval routing',()=>{
 it('uses an exclusive Lab scheme while preserving production links',()=>{
  expect(tvLink(link,true)).toBe('cinemusic-lab://pair?mode=link&id='+link.id);
  expect(tvLink(link)).toBe('https://cinemusic.web.app/tv-connect?mode=link&id='+link.id);
  expect(parseTvLink(tvLink(link,true))).toEqual(link);
  expect(parseTvLink(tvLink(link))).toEqual(link);
 });
 it('uses the same isolated routing for phone-assisted TV search',()=>{
  const search={...link,mode:'search' as const};expect(parseTvLink(tvLink(search,true))).toEqual(search);
 });
 it('rejects untrusted links and malformed session identifiers',()=>{
  expect(parseTvLink('https://other.example/tv-connect?mode=link&id='+link.id)).toBeNull();
  expect(parseTvLink('cinemusic-lab://other?mode=link&id='+link.id)).toBeNull();
  expect(parseTvLink('cinemusic-lab://pair?mode=link&id=bad')).toBeNull();
 });
});

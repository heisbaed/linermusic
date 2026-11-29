import {describe,it,expect} from 'vitest';
import type {SearchResult} from '@/shared/contracts';
import {inferredRecordingLookup,cleanSongResults,displaySongTitle} from './catalogQuality';
const renamed:SearchResult={type:'track',id:'owner-other',title:'Original Duo - Another Song (Official Video)',durationMs:180000,artists:[{id:'UC_owner',name:'New Duo Name',kind:'artist',verifiedArtist:true}],musicVideoType:'MUSIC_VIDEO_TYPE_OMV'};
describe('renamed recording owners',()=>{
 it('recovers title and verified owner without a per-artist alias table',()=>{
  expect(inferredRecordingLookup([renamed],'Missing Song Original Duo Guest')).toEqual({title:'missing song',owners:['new duo name']});
 });
 it('does not trust a repost or guess a title from an artist-only request',()=>{
  expect(inferredRecordingLookup([{...renamed,artists:[{id:'reposter',name:'Reposter',kind:'uploader'}]}],'Missing Song Original Duo')).toBeNull();
  expect(inferredRecordingLookup([renamed],'Original Duo songs')).toBeNull();
 });
 it('hides upload labels while retaining actual version names and song titles',()=>{
  for(const title of ['Song (OfficialVideo)','Song [4K Official Music Video]','Song - Video Song','Song Official Lyrical Video','Song (Official Audio 2026)'])expect(displaySongTitle(title)).toBe('Song');
  expect(displaySongTitle('Song (Acoustic)')).toBe('Song (Acoustic)');expect(displaySongTitle('Song (Live)')).toBe('Song (Live)');expect(displaySongTitle('Video Games')).toBe('Video Games');expect(displaySongTitle('Song (Remix)')).toBe('Song (Remix)');
 });
 it('cleans a lyric-video suffix without losing the recording title',()=>{expect(displaySongTitle('Aika & Nahreel feat Diamond Platnumz - Katika Lyrics Video','Aika & Nahreel')).toBe('Katika');});
 it('keeps the requested renamed owner above other verified artists with the same title',()=>{
  const wrong:SearchResult={...renamed,id:'wrong',title:'Missing Song',artists:[{id:'UC_other',name:'Another Artist',verifiedArtist:true}]};
  const requested:SearchResult={...renamed,id:'requested',title:'Original Duo feat Guest - Missing Song Lyrics Video',artists:[{id:'UC_new',name:'Original Duo',kind:'uploader',verifiedArtist:false}],musicVideoType:'MUSIC_VIDEO_TYPE_UGC'};
  expect(cleanSongResults([wrong,requested],'Missing Song Old Duo Guest',new Set(),new Set(['original duo']))[0].id).toBe('requested');
 });
 it('ranks the recovered official recording above a matching repost title',()=>{
  const original:SearchResult={...renamed,id:'original',title:'Missing Song'};
  const repost:SearchResult={type:'track',id:'repost',title:'Missing Song Original Duo Guest',durationMs:180000,artists:[{id:'UC_repost',name:'Reposter',kind:'uploader'}],musicVideoType:'MUSIC_VIDEO_TYPE_UGC'};
  expect(cleanSongResults([repost,original],'Missing Song Original Duo Guest',new Set(),new Set(['new duo name']))[0].id).toBe('original');
 });
});

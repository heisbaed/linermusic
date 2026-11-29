import {describe,it,expect} from 'vitest';
import {deduplicatePlaylist} from './smartFeatures';
const base={id:'video',title:'One More Night',artist:'Test Artist',durationMs:200000,videoSource:true};
describe('DJ recording preference',()=>{
 it('uses the clean audio counterpart at the same queue position',()=>expect(deduplicatePlaylist([base,{...base,id:'audio',videoSource:false}],true).map(s=>s.id)).toEqual(['audio']));
 it('preserves the default selection outside the DJ context',()=>expect(deduplicatePlaylist([base,{...base,id:'audio',videoSource:false}]).map(s=>s.id)).toEqual(['video']));
 it('does not collapse a remix, another artist or a different edit',()=>expect(deduplicatePlaylist([base,{...base,id:'remix',title:'One More Night (Remix)',videoSource:false},{...base,id:'cover',artist:'Other Artist',videoSource:false},{...base,id:'edit',durationMs:150000,videoSource:false}],true)).toHaveLength(4));
});

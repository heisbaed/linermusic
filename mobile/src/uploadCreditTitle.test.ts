import {describe,it,expect} from 'vitest';
import {displaySongTitle} from './catalogQuality';
describe('upload artist credits',()=>{
 it('recognizes spacing differences in a multi-artist upload prefix',()=>expect(displaySongTitle('Oceanbiller, Omaannn, Tskay - Xigubu x Nozzi (Official Video)','Ocean Biller, Tskay, Omaan')).toBe('Xigubu x Nozzi'));
 it('preserves title phrases that merely mention the artist',()=>expect(displaySongTitle('Life with Ocean Biller - Part Two','Ocean Biller')).toBe('Life with Ocean Biller - Part Two'));
 it('keeps a title that has no known artist-credit prefix',()=>expect(displaySongTitle('Gidi','Diamond Platnumz')).toBe('Gidi'));
});

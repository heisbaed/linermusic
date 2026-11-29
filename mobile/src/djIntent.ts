import { MUSIC_GENRES } from './musicPreferences';
import { searchText } from './catalogQuality';
export interface DjIntent { query:string; genre:string; category:string; mood:string; broad:boolean; relative:boolean; longMix:boolean }
const aliases:Record<string,string[]>={afrobeats:['afrobeat','afro beats','afro'],gospel:['injili','christian','worship','praise'],rnb:['rnb','r n b','rhythm and blues'],'hip-hop':['hiphop','rap'],'bongo-flava':['bongo'],electronic:['edm']};
const moods:Array<[RegExp,string]>=[
 [/\b(heartbreak|heartbroken|breakup|broken heart|sad|lonely|loneliness|depressed|sorrow|sorrowful|mourning|heartache|hurting|cry|crying|huzuni|kuachwa|maumivu)\b/,'sad'],
 [/\b(calm|chill|relax|relaxing|tulivu|quiet|soft|unwind|stress|rainy|rain|mellow|slow|gentle|peaceful|soothing|sunset|laid back|laidback|low key)\b/,'chill'],
 [/\b(workout|gym|running|run|exercise|fitness|mazoezi)\b/,'workout'],
 [/\b(energetic|energy|upbeat|up tempo|uptempo|lively|motivation|motivational|hype|powerful)\b/,'energize'],
 [/\b(happy|joy|joyful|cheerful|feel good|uplifting|furaha)\b/,'feel good'],
 [/\b(romance|romantic|love songs|date night|mapenzi)\b/,'romance'],
 [/\b(focus|study|studying|concentration|concentrate|working|work)\b/,'focus'],
 [/\b(sleep|sleeping|bedtime|lullaby|kulala)\b/,'sleep'],
 [/\b(party|sherehe|dance party|dancing)\b/,'party'],
 [/\b(driving|drive|commute|road trip|safari)\b/,'commute'],
 [/\b(gaming|game)\b/,'gaming'],[/\b(angry|anger|rage|furious|frustrated)\b/,'anger'],[/\b(nostalgia|nostalgic|throwback|old school)\b/,'nostalgia'],[/\b(morning|asubuhi|night|usiku)\b/,'chill'],
];
const negated=(prefix:string)=>/\b(no|not|without|avoid|exclude|except|don t want|do not want)\s+(?:any\s+)?$/.test(prefix);
function positive(text:string,pattern:RegExp){return [...text.matchAll(new RegExp(pattern.source,'g'))].some(match=>!negated(text.slice(0,match.index)));}
export function djIntent(request:string):DjIntent {
 const normalized=searchText(request);
 const genre=MUSIC_GENRES.find(item=>[item.label,...aliases[item.id]||[]].some(label=>{
  const at=(' '+normalized+' ').indexOf(' '+searchText(label)+' ');
  return at>=0&&!negated(normalized.slice(0,at));
 }))?.label||'';
 const mood=moods.find(([pattern])=>positive(normalized,pattern))?.[1]||'';
 const relative=!genre&&/\b(more like this|like this song|like the current song|same vibe|similar to this|more of this)\b/.test(normalized);
 const longMix=/\b(dj mix|nonstop|non stop|continuous mix|live set|hour long)\b/.test(normalized);
 let query=request.trim().replace(/^(?:please\s+)?(?:play|find|recommend)(?:\s+me)?\s+/i,'').replace(/\s+and similar artists\s*$/i,'').replace(/^(?:more\s+)?(?:songs?\s+)?(?:similar to|like)\s+/i,'');
 const by=query.match(/^(.+?)\s+(?:by|from)\s+(.+)$/i);
 if(by&&(searchText(by[1])===searchText(genre)||/\b(music|songs|tracks)\b/.test(searchText(by[1]))))query=by[2];
 const specific=!!by||/\b(like|similar to|feat|ft)\b/.test(normalized)||/and similar artists/i.test(request);
 const category=genre||(!specific?mood:'');
 return {genre,mood,relative,category,broad:!!category&&!specific,query:category&&!specific?category:query||request.trim(),longMix};
}

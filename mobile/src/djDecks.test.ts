import {describe,expect,it} from 'vitest';
import {crossfaderToIncoming,nextDeckSlots} from './djDecks';
describe('physical DJ deck handovers',()=>{
 it('keeps the next song on its physical deck throughout a blend',()=>{
  const start=nextDeckSlots({active:0},'first','second');
  const blending=nextDeckSlots(start,'second','third','first');
  expect(blending).toEqual({active:1,left:'first',right:'second'});
  expect(nextDeckSlots(blending,'second','third')).toEqual({active:1,left:'third',right:'second'});
 });
 it('returns to the outgoing deck when a manual blend is reversed',()=>{
  const blending=nextDeckSlots({active:0,left:'first',right:'second'},'second','third','first');
  expect(nextDeckSlots(blending,'first','second')).toEqual({active:0,left:'first',right:'second'});
 });
 it('maps the physical A/B fader in both transition directions',()=>{
  expect(crossfaderToIncoming(.3,1)).toBe(.3);
  expect(crossfaderToIncoming(.3,0)).toBe(.7);
 });
});

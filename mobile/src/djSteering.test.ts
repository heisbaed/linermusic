import {describe,it,expect} from 'vitest';
import {steerDjRequest} from './djSteering';
import {djIntent} from './djIntent';
describe('DJ session steering',()=>{
 it('keeps sadness and the genre when lowering the energy',()=>expect(djIntent(steerDjRequest('sad Afrobeats','slower'))).toMatchObject({mood:'sad',genre:'Afrobeats'}));
 it('raises energy while preserving the requested emotional mood',()=>expect(djIntent(steerDjRequest('sad Afrobeats','energy'))).toMatchObject({mood:'sad',genre:'Afrobeats'}));
 it('retains the exact music request for a fresh or discovery set',()=>{expect(steerDjRequest('Gospel by Mercy Chinwo','stay')).toBe('Gospel by Mercy Chinwo');expect(steerDjRequest('Gospel by Mercy Chinwo','discover')).toBe('Gospel by Mercy Chinwo');});
});

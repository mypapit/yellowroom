import { Mixer } from './mixer.js';
registerProcessor('yellowroom', class extends AudioWorkletProcessor {
  constructor() { super(); this.mixer = new Mixer(); this.port.onmessage = e => this.mixer.handle(e.data); }
  process(_, [out]) { if (out.length > 1) this.mixer.pull(out[0], out[1]); return true; }
});

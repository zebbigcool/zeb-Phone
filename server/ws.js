'use strict';
// Minimal RFC 6455 server side, so the server needs no npm packages.
const crypto = require('crypto');
const { EventEmitter } = require('events');

const MAX_MESSAGE = 64 * 1024; // the mod only sends small JSON signalling frames

class WsConnection extends EventEmitter {
  constructor(socket) {
    super();
    this.socket = socket;
    this.open = true;
    this.lastSeen = Date.now();
    this.buffer = Buffer.alloc(0);
    this.parts = [];
    this.partsLength = 0;
    socket.setNoDelay(true);
    socket.on('data', (d) => this.onData(d));
    socket.on('close', () => this.destroy());
    socket.on('error', () => this.destroy());
  }

  onData(data) {
    this.lastSeen = Date.now();
    this.buffer = Buffer.concat([this.buffer, data]);
    while (this.open && this.buffer.length >= 2) {
      const b0 = this.buffer[0];
      const b1 = this.buffer[1];
      let length = b1 & 0x7f;
      let offset = 2;
      if (length === 126) {
        if (this.buffer.length < 4) return;
        length = this.buffer.readUInt16BE(2);
        offset = 4;
      } else if (length === 127) {
        return this.close(1009); // larger than anything we accept
      }
      if (!(b1 & 0x80) || length > MAX_MESSAGE) return this.close(1002);
      if (this.buffer.length < offset + 4 + length) return;
      const mask = this.buffer.subarray(offset, offset + 4);
      const payload = Buffer.from(this.buffer.subarray(offset + 4, offset + 4 + length));
      for (let i = 0; i < payload.length; i++) payload[i] ^= mask[i & 3];
      this.buffer = this.buffer.subarray(offset + 4 + length);
      this.onFrame(b0 & 0x0f, Boolean(b0 & 0x80), payload);
    }
  }

  onFrame(opcode, fin, payload) {
    if (opcode === 0x8) return this.close(1000);
    if (opcode === 0x9) return this.write(0xa, payload);
    if (opcode === 0xa) return;
    this.parts.push(payload);
    this.partsLength += payload.length;
    if (this.partsLength > MAX_MESSAGE) return this.close(1009);
    if (!fin) return;
    const text = Buffer.concat(this.parts).toString('utf8');
    this.parts = [];
    this.partsLength = 0;
    this.emit('message', text);
  }

  write(opcode, payload) {
    if (!this.open) return;
    // Drop clients that stop reading instead of buffering without limit.
    if (this.socket.writableLength > 4 * 1024 * 1024) return this.destroy();
    let header;
    if (payload.length < 126) {
      header = Buffer.from([0x80 | opcode, payload.length]);
    } else if (payload.length < 65536) {
      header = Buffer.from([0x80 | opcode, 126, payload.length >> 8, payload.length & 0xff]);
    } else {
      header = Buffer.alloc(10);
      header[0] = 0x80 | opcode;
      header[1] = 127;
      header.writeBigUInt64BE(BigInt(payload.length), 2);
    }
    this.socket.write(Buffer.concat([header, payload]));
  }

  send(value) {
    this.write(0x1, Buffer.from(typeof value === 'string' ? value : JSON.stringify(value)));
  }

  close(code = 1000) {
    if (!this.open) return;
    const payload = Buffer.alloc(2);
    payload.writeUInt16BE(code);
    this.write(0x8, payload);
    this.socket.end();
    this.destroy();
  }

  destroy() {
    if (!this.open) return;
    this.open = false;
    this.socket.destroy();
    this.emit('close');
  }
}

function accept(req, socket) {
  const key = req.headers['sec-websocket-key'];
  if (!key) {
    socket.destroy();
    return null;
  }
  const hash = crypto.createHash('sha1').update(key + '258EAFA5-E914-47DA-95CA-C5AB0DC85B11').digest('base64');
  socket.write('HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n'
    + `Sec-WebSocket-Accept: ${hash}\r\n\r\n`);
  return new WsConnection(socket);
}

module.exports = { accept };

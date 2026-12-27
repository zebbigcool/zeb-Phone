'use strict';
const fs = require('fs');
const path = require('path');

const EMPTY = {
  users: {}, sessions: {}, friendships: {}, requests: {}, blocks: {}, messages: [], groups: {},
  groupMessages: [], blobs: {}, videos: {}, comments: {}, follows: {},
};

function open(dir) {
  const blobDir = path.join(dir, 'blobs');
  fs.mkdirSync(blobDir, { recursive: true, mode: 0o700 });
  const file = path.join(dir, 'db.json');
  // A corrupt database must stop the server, not be silently replaced by an empty one.
  const db = { ...structuredClone(EMPTY), ...(fs.existsSync(file) ? JSON.parse(fs.readFileSync(file, 'utf8')) : {}) };
  let pending = null;

  function flush() {
    clearTimeout(pending);
    pending = null;
    fs.writeFileSync(file + '.tmp', JSON.stringify(db), { mode: 0o600 });
    fs.renameSync(file + '.tmp', file);
  }

  return {
    db,
    flush,
    save() {
      if (!pending) pending = setTimeout(flush, 500);
    },
    writeBlob(key, bytes) {
      fs.writeFileSync(path.join(blobDir, key), bytes, { mode: 0o600 });
    },
    readBlob(key) {
      return fs.readFileSync(path.join(blobDir, key));
    },
    deleteBlob(key) {
      fs.rmSync(path.join(blobDir, key), { force: true });
    },
  };
}

module.exports = { open };

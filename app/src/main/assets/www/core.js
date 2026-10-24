import {BASE,memoText} from './text-compare.js';
export function formatTime(value) {
  if (!Number.isFinite(value) || value < 0) return '–:––';
  const seconds = Math.floor(value);
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;
}

export function parseFilename(name) {
  const clean = String(name).replace(/\.[^.]+$/, '').replace(/_/g, ' ').trim();
  const parts = clean.split(/\s+-\s+/);
  if (parts.length > 1) return { artist: parts.shift().trim(), title: parts.join(' - ').trim() || clean };
  return { artist: 'Artista desconhecido', title: clean || 'Sem título' };
}

export const normalize = memoText(text => String(text ?? '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLocaleLowerCase('pt-BR'));

export function filterTracks(tracks, filter, query, favorites) {
  const search = normalize(query).trim();
  return tracks.filter(track => (filter !== 'favorites' || favorites.has(track.id)) &&
    (filter !== 'imports' || !track.demo) && (filter !== 'demos' || track.demo) &&
    (filter !== 'videos' || track.kind === 'video') &&
    (!search || normalize(`${track.title} ${track.artist} ${track.album}`).includes(search)));
}

export function sortTracks(tracks, order) {
  return [...tracks].sort((a, b) => {
    if (order === 'title' || order === 'artist') return BASE.compare(a[order], b[order]);
    return (b.addedAt || 0) - (a.addedAt || 0);
  });
}

export function shuffleArray(items, random = Math.random) {
  const result = [...items];
  for (let i = result.length - 1; i > 0; i--) {
    const j = Math.floor(random() * (i + 1));
    [result[i], result[j]] = [result[j], result[i]];
  }
  return result;
}

export function upcomingIds(queue, currentId, repeat = 'off') {
  const index = queue.indexOf(currentId);
  if (index < 0) return [...queue];
  return repeat === 'all' ? [...queue.slice(index + 1), ...queue.slice(0, index)] : queue.slice(index + 1);
}

export function nextId(queue, currentId, { direction = 1, repeat = 'off', automatic = false } = {}) {
  if (!queue.length) return null;
  if (automatic && repeat === 'one') return currentId;
  const index = queue.indexOf(currentId);
  if (index < 0) return queue[0];
  const next = index + direction;
  if (next >= 0 && next < queue.length) return queue[next];
  if (automatic && repeat !== 'all') return null;
  return queue[(next + queue.length) % queue.length];
}

export function fileSignature(file) {
  return `${file.name}:${file.size}:${file.lastModified || 0}`;
}

const audioTypes = {mp3:'audio/mpeg',m4a:'audio/mp4',aac:'audio/aac',wav:'audio/wav',ogg:'audio/ogg',oga:'audio/ogg',flac:'audio/flac',opus:'audio/ogg',aif:'audio/aiff',aiff:'audio/aiff'};
const videoTypes = {mp4:'video/mp4',m4v:'video/mp4',webm:'video/webm',ogv:'video/ogg',mov:'video/quicktime',mkv:'video/x-matroska',avi:'video/x-msvideo', '3gp':'video/3gpp'};

export function mediaInfo(file) {
  const extension = String(file.name || '').split('.').pop().toLowerCase();
  const type = String(file.type || '').toLowerCase().split(';')[0].trim();
  if (!audioTypes[extension] && !videoTypes[extension] && !/^(audio|video)\//.test(type)) return null;
  const kind = extension === 'flac' || type.startsWith('audio/') ? 'audio' : type.startsWith('video/') || videoTypes[extension] ? 'video' : 'audio';
  const mime = extension === 'flac' ? 'audio/flac' : /^(audio|video)\//.test(type) ? type : audioTypes[extension] || videoTypes[extension];
  const format = extension === 'flac' ? 'FLAC' : (audioTypes[extension] || videoTypes[extension] ? extension : type.split('/')[1] || kind).toUpperCase();
  return {kind, mime, format};
}

export function formatTechnical(track) {
  const parts = [];
  if (track.bitDepth > 0) parts.push(`${track.bitDepth} bits`);
  if (track.sampleRate > 0) parts.push(`${new Intl.NumberFormat('pt-BR', {maximumFractionDigits:3}).format(track.sampleRate / 1000)} kHz`);
  if (track.channels > 0) parts.push(track.channels === 2 ? 'Estéreo' : track.channels === 1 ? 'Mono' : `${track.channels} canais`);
  if (track.kind === 'video' && track.width > 0 && track.height > 0) parts.push(`${track.width} × ${track.height}`);
  return parts.join(' · ');
}

const syncSafe = (b, at) => ((b[at] & 127) << 21) | ((b[at + 1] & 127) << 14) | ((b[at + 2] & 127) << 7) | (b[at + 3] & 127);
const int32 = (b, at) => (b[at] * 16777216) + (b[at + 1] << 16) + (b[at + 2] << 8) + b[at + 3];
const ascii = b => String.fromCharCode(...b);

function tagText(bytes) {
  const encoding = bytes[0];
  const codec = ['windows-1252', 'utf-16', 'utf-16be', 'utf-8'][encoding];
  if (!codec) return '';
  return new TextDecoder(codec).decode(bytes.slice(1)).replace(/\0/g, '').trim();
}

function picture(bytes) {
  if (!bytes.length) return null;
  let pos = 1;
  while (pos < bytes.length && bytes[pos] !== 0) pos++;
  const mime = ascii(bytes.slice(1, pos)).toLowerCase();
  if (!['image/jpeg', 'image/jpg', 'image/png', 'image/webp', 'image/gif'].includes(mime)) return null;
  pos += 2;
  const wide = bytes[0] === 1 || bytes[0] === 2;
  while (pos < bytes.length) {
    if (bytes[pos] === 0 && (!wide || bytes[pos + 1] === 0)) { pos += wide ? 2 : 1; break; }
    pos += wide ? 2 : 1;
  }
  if (pos >= bytes.length) return null;
  return new Blob([bytes.slice(pos)], { type: mime === 'image/jpg' ? 'image/jpeg' : mime });
}

export async function readTags(file) {
  const result = {};
  try {
    const header = new Uint8Array(await file.slice(0,10).arrayBuffer());
    if (ascii(header.slice(0,4)) === 'fLaC') return await readFlacTags(file);
    // Legacy library refreshes read the tags, never megabytes of untagged audio.
    const tagged=header.length===10 && ascii(header.slice(0,3))==='ID3';
    const length=tagged?Math.min(4*1024*1024,syncSafe(header,6)+10):10;
    const bytes=length>10?new Uint8Array(await file.slice(0,length).arrayBuffer()):header;
    if (ascii(bytes.slice(0, 3)) === 'ID3' && [3, 4].includes(bytes[3]) && !(bytes[5] & 128)) {
      const version = bytes[3];
      const limit = Math.min(bytes.length, syncSafe(bytes, 6) + 10);
      let pos = 10;
      if (bytes[5] & 64) pos += version === 4 ? syncSafe(bytes, pos) : int32(bytes, pos) + 4;
      while (pos + 10 <= limit) {
        const id = ascii(bytes.slice(pos, pos + 4));
        if (!/^[A-Z0-9]{4}$/.test(id)) break;
        const length = version === 4 ? syncSafe(bytes, pos + 4) : int32(bytes, pos + 4);
        const flags = bytes[pos + 9];
        if (length <= 0 || pos + 10 + length > limit) break;
        if (!(flags & (version === 4 ? 79 : 224))) {
          const content = bytes.slice(pos + 10, pos + 10 + length);
          const field = { TIT2:'title', TPE1:'artist', TALB:'album', TPE2:'albumArtist', TRCK:'trackNumber', TPOS:'discNumber', TCON:'genre' }[id];
          if (field) {const value=tagText(content);result[field]=['trackNumber','discNumber'].includes(field)?parseInt(value,10)||undefined:value;}
          if (id === 'APIC') result.cover = picture(content);
        }
        pos += 10 + length;
      }
    }
    if ((!result.title || !result.artist || !result.album) && file.size >= 128) {
      const tail = new Uint8Array(await file.slice(-128).arrayBuffer());
      if (ascii(tail.slice(0, 3)) === 'TAG') {
        const decode = (start, end) => new TextDecoder('windows-1252').decode(tail.slice(start, end)).replace(/\0/g, '').trim();
        result.title ||= decode(3, 33);
        result.artist ||= decode(33, 63);
        result.album ||= decode(63, 93);
      }
    }
  } catch { /* Filename metadata remains available for every supported audio format. */ }
  if(!result.artist&&result.albumArtist)result.artist=result.albumArtist;
  return result;
}

// RFC 9639: read bounded metadata blocks rather than loading the audio into RAM.
export async function readFlacTags(file) {
  const result = {format:'FLAC', mime:'audio/flac', kind:'audio'};
  const marker = new Uint8Array(await file.slice(0,4).arrayBuffer());
  if (ascii(marker) !== 'fLaC') return {};
  let offset = 4;
  let preferredCover = false;
  const utf8 = new TextDecoder('utf-8');
  try {
    for (let count = 0; count < 128 && offset + 4 <= file.size; count++) {
      const header = new Uint8Array(await file.slice(offset,offset+4).arrayBuffer());
      const last = (header[0] & 128) !== 0;
      const type = header[0] & 127;
      const length = (header[1] << 16) | (header[2] << 8) | header[3];
      offset += 4;
      if (offset + length > file.size || type === 127) break;
      if ([0,4,6].includes(type) && length <= 12*1024*1024) {
        const bytes = new Uint8Array(await file.slice(offset,offset+length).arrayBuffer());
        const data = new DataView(bytes.buffer,bytes.byteOffset,bytes.byteLength);
        if (type === 0 && length === 34) {
          const high = data.getUint32(10);
          const low = data.getUint32(14);
          result.sampleRate = high >>> 12;
          result.channels = ((high >>> 9) & 7) + 1;
          result.bitDepth = ((high >>> 4) & 31) + 1;
          const totalSamples = (high & 15)*4294967296 + low;
          if (result.sampleRate > 0 && totalSamples > 0) result.duration = totalSamples/result.sampleRate;
        }
        if (type === 4 && length >= 8) {
          let at = 4 + data.getUint32(0,true);
          if (at + 4 <= length) {
            const fields = Math.min(data.getUint32(at,true),10000); at += 4;
            for (let n=0;n<fields && at+4<=length;n++) {
              const size = data.getUint32(at,true); at += 4;
              if (at+size>length) break;
              const text = utf8.decode(bytes.slice(at,at+Math.min(size,65536))); at += size;
              const equal = text.indexOf('=');
              if (equal<1) continue;
              const key=text.slice(0,equal).toUpperCase();
              const value=text.slice(equal+1).replace(/\0/g,'').trim();
              const field={TITLE:'title',ARTIST:'artist',ALBUM:'album',ALBUMARTIST:'albumArtist','ALBUM ARTIST':'albumArtist',TRACKNUMBER:'trackNumber',DISCNUMBER:'discNumber',GENRE:'genre'}[key];
              if(field&&value){if(['trackNumber','discNumber'].includes(field))result[field]=parseInt(value,10)||undefined;else result[field]=result[field]?`${result[field]} / ${value}`:value;}
            }
          }
        }
        if (type === 6 && length >= 32) {
          const pictureType=data.getUint32(0);
          const mimeLength=data.getUint32(4);
          let at=8;
          if (at+mimeLength+4<=length) {
            const mime=utf8.decode(bytes.slice(at,at+mimeLength)).toLowerCase(); at+=mimeLength;
            const descriptionLength=data.getUint32(at); at+=4+descriptionLength;
            if (at+20<=length && ['image/jpeg','image/png','image/webp','image/gif'].includes(mime)) {
              at+=16;
              const imageLength=data.getUint32(at); at+=4;
              if (imageLength>0 && at+imageLength<=length && (!result.cover || pictureType===3 && !preferredCover)) {
                result.cover=new Blob([bytes.slice(at,at+imageLength)],{type:mime});
                preferredCover=pictureType===3;
              }
            }
          }
        }
      }
      offset += length;
      if (last) break;
    }
  } catch { /* Keep valid fields from earlier blocks when a later block is malformed. */ }
  if (!result.artist && result.albumArtist) result.artist=result.albumArtist;
  return result;
}

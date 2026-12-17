#!/usr/bin/env node
/**
 * Automatic Google Drive Uploader for F4 Select & Copy (APK + ChromeOS Extension ZIP)
 *
 * Syncs to Google Drive:
 *   - F4 Select & Copy/f4-select-copy.apk
 *   - F4 Select & Copy/APK Releases/f4-select-copy-v<version>-<YYYY-MM-DD_HH-MM>.apk
 *   - F4 Select & Copy/f4-select-copy-chromebook.zip (if present)
 */
import { execFile } from 'node:child_process';
import { promisify } from 'node:util';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const execFileAsync = promisify(execFile);
const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT_DIR = path.resolve(__dirname, '..');

const DEFAULT_APK_PATH = path.join(ROOT_DIR, 'releases/f4-select-copy.apk');
const DEFAULT_ZIP_PATH = path.join(ROOT_DIR, 'releases/f4-select-copy-chromebook.zip');
const BUILD_GRADLE_PATH = path.join(ROOT_DIR, 'android/app/build.gradle');

const DRIVE_ROOT_FOLDER = 'F4 Select & Copy';
const DRIVE_APK_RELEASES_FOLDER = 'APK Releases';
const APK_MIME = 'application/vnd.android.package-archive';
const ZIP_MIME = 'application/zip';
const FOLDER_MIME = 'application/vnd.google-apps.folder';

function parseJsonSafe(raw, fallback = null) {
  try {
    return JSON.parse(raw);
  } catch {
    return fallback;
  }
}

function extractDriveId(stdout = '') {
  const parsed = parseJsonSafe(stdout);
  if (parsed?.id) return String(parsed.id);
  if (parsed?.file?.id) return String(parsed.file.id);
  const m = String(stdout).match(/\/(?:d|folders)\/([a-zA-Z0-9_-]{15,})/);
  if (m) return m[1];
  const line = String(stdout).match(/(?:ID|Id|id)\s*[:=]\s*([a-zA-Z0-9_-]{15,})/);
  return line ? line[1] : '';
}

function readAppVersion() {
  try {
    const raw = fs.readFileSync(BUILD_GRADLE_PATH, 'utf8');
    const m = raw.match(/versionName\s+["']([^"']+)["']/);
    return m ? m[1] : '1.0.0';
  } catch {
    return '1.0.0';
  }
}

function formatTimestamp(d = new Date()) {
  const pad = (n) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}_${pad(d.getHours())}-${pad(d.getMinutes())}`;
}

async function runGdrive(args) {
  const { stdout } = await execFileAsync('gdrive', args, { maxBuffer: 20 * 1024 * 1024 });
  return stdout.trim();
}

async function ensureFolder(name, parentId = null) {
  const searchArgs = ['readonly', 'search', '--name-exact', name, '--json'];
  if (parentId) {
    searchArgs.push('--parent-id', parentId);
  }
  const raw = await runGdrive(searchArgs);
  const items = parseJsonSafe(raw, []) || [];
  const existing = items.find(
    (it) => it.name === name && it.mimeType === FOLDER_MIME && !it.trashed
  );
  if (existing?.id) {
    return existing.id;
  }

  const mkdirArgs = ['mutate', 'mkdir', name];
  if (parentId) {
    mkdirArgs.push('--parent', parentId);
  }
  const createdOut = await runGdrive(mkdirArgs);
  const newId = extractDriveId(createdOut);
  if (!newId) {
    throw new Error(`Failed to extract folder ID when creating "${name}": ${createdOut}`);
  }
  return newId;
}

async function findFileInFolder(name, parentId) {
  const raw = await runGdrive([
    'readonly',
    'search',
    '--name-exact',
    name,
    '--parent-id',
    parentId,
    '--json'
  ]);
  const items = parseJsonSafe(raw, []) || [];
  return items.find((it) => it.name === name && it.mimeType !== FOLDER_MIME && !it.trashed) || null;
}

async function upsertFileInFolder(localPath, targetName, parentId, mimeType) {
  const existing = await findFileInFolder(targetName, parentId);
  const stagingDir = fs.mkdtempSync('/tmp/f4-drive-upload-');
  const stagedPath = path.join(stagingDir, targetName);
  fs.copyFileSync(localPath, stagedPath);

  try {
    let fileId = '';
    if (existing?.id) {
      await runGdrive(['mutate', 'update', existing.id, stagedPath, '--mime-type', mimeType]);
      fileId = existing.id;
    } else {
      const out = await runGdrive([
        'mutate',
        'upload',
        stagedPath,
        '--parent',
        parentId,
        '--mime-type',
        mimeType
      ]);
      fileId = extractDriveId(out);
    }
    if (!fileId) {
      const refetched = await findFileInFolder(targetName, parentId);
      fileId = refetched?.id || '';
    }
    const infoRaw = await runGdrive(['readonly', 'info', fileId, '--json']);
    return parseJsonSafe(infoRaw, { id: fileId });
  } finally {
    fs.rmSync(stagingDir, { recursive: true, force: true });
  }
}

async function main() {
  if (!fs.existsSync(DEFAULT_APK_PATH)) {
    throw new Error(`APK not found at ${DEFAULT_APK_PATH}`);
  }

  const rootFolderId = await ensureFolder(DRIVE_ROOT_FOLDER);
  const releasesFolderId = await ensureFolder(DRIVE_APK_RELEASES_FOLDER, rootFolderId);

  const version = readAppVersion();
  const stamp = formatTimestamp();

  // 1. Canonical APK: F4 Select & Copy/f4-select-copy.apk
  const canonicalApk = await upsertFileInFolder(
    DEFAULT_APK_PATH,
    'f4-select-copy.apk',
    rootFolderId,
    APK_MIME
  );

  // 2. Versioned Release APK: F4 Select & Copy/APK Releases/f4-select-copy-v1.0.0-<timestamp>.apk
  const versionedName = `f4-select-copy-v${version}-${stamp}.apk`;
  const versionedApk = await upsertFileInFolder(
    DEFAULT_APK_PATH,
    versionedName,
    releasesFolderId,
    APK_MIME
  );

  // 3. Companion ChromeOS Extension ZIP: F4 Select & Copy/f4-select-copy-chromebook.zip
  let chromebookZip = null;
  if (fs.existsSync(DEFAULT_ZIP_PATH)) {
    chromebookZip = await upsertFileInFolder(
      DEFAULT_ZIP_PATH,
      'f4-select-copy-chromebook.zip',
      rootFolderId,
      ZIP_MIME
    );
  }

  const summary = {
    folderId: rootFolderId,
    folderUrl: `https://drive.google.com/drive/folders/${rootFolderId}`,
    releasesFolderId,
    canonicalApk: {
      id: canonicalApk?.id,
      name: canonicalApk?.name,
      url: canonicalApk?.webViewLink || `https://drive.google.com/file/d/${canonicalApk?.id}/view`
    },
    versionedApk: {
      id: versionedApk?.id,
      name: versionedApk?.name,
      url: versionedApk?.webViewLink || `https://drive.google.com/file/d/${versionedApk?.id}/view`
    },
    chromebookZip: chromebookZip
      ? {
          id: chromebookZip?.id,
          name: chromebookZip?.name,
          url: chromebookZip?.webViewLink || `https://drive.google.com/file/d/${chromebookZip?.id}/view`
        }
      : null
  };

  console.log(JSON.stringify(summary, null, 2));
}

main().catch((err) => {
  console.error('[upload-apk-to-drive] Error:', err.message || err);
  process.exit(1);
});

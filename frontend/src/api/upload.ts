import { getImportApplicationsUrl } from '@/api/generated/client/ecsp';
import type { ImportResult } from '@/api/generated/client/model';
import { httpFetch } from './http';

/** The three accepted upload types (DEC-INPUT-FORMATS): PDF, DOCX, ODT. Also used as the Dropzone `accept` list (16.12.3). */
export const UPLOAD_MIME_TYPES = [
  'application/pdf',
  'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
  'application/vnd.oasis.opendocument.text',
] as const;

/** `accept` attribute of the hidden file input: extensions first, because some browsers report an empty MIME type for .odt. */
export const UPLOAD_ACCEPT = `.pdf,.docx,.odt,${UPLOAD_MIME_TYPES.join(',')}`;

const EXTENSION: Record<string, string> = {
  'application/pdf': 'pdf',
  'application/vnd.openxmlformats-officedocument.wordprocessingml.document': 'docx',
  'application/vnd.oasis.opendocument.text': 'odt',
};

/** UC-01: ALL queued files in ONE request (FR-01.1 batch; FR-01.6 isolation is demonstrated by Java). */
export function importApplicationsNeutral(postingId: number, files: File[]): Promise<ImportResult> {
  const form = new FormData();
  files.forEach((file, index) => {
    // Unknown or empty MIME type: the lower-cased extension, which is one of pdf/docx/odt because the Dropzone admits a file only
    // when its MIME type or its extension is one of the three (16.12.3.2); no user text ever reaches a part name.
    const fromName = (file.name.split('.').pop() ?? '').toLowerCase();
    const ext =
      EXTENSION[file.type] ?? (['pdf', 'docx', 'odt'].includes(fromName) ? fromName : null);
    if (ext === null) throw new Error('upload type outside PDF/DOCX/ODT'); // unreachable: such files get a clientRejection and are never sent
    // R-FE-6: the original file name never leaves the browser.
    form.append('files', file, `file-${index + 1}.${ext}`);
  });
  return httpFetch<ImportResult>(getImportApplicationsUrl(postingId), {
    method: 'POST',
    body: form,
  });
}

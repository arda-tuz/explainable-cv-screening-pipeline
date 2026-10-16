/**
 * Mirror of the container request limit of 17.2.6 (200 MB); the server is authoritative. The file-count cap is
 * `SystemInfoView.maxFilesPerUpload`, never a constant here (16.0 P8).
 */
export const UPLOAD_MAX_REQUEST_BYTES = 209715200;

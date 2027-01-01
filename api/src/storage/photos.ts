const nameOf = (hash: string): string => `photos/${hash}`;

/** Falso si el contenido no es el de esa huella. Repetir una que ya está no cambia nada. */
export async function savePhoto(files: R2Bucket, hash: string, bytes: ArrayBuffer): Promise<boolean> {
  if (await files.head(nameOf(hash))) return true;
  try {
    await files.put(nameOf(hash), bytes, { sha256: hash, httpMetadata: { contentType: "image/jpeg" } });
    return true;
  } catch (error) {
    if (error instanceof Error && /\(10037\)/u.test(error.message)) return false;
    throw error;
  }
}

export const openPhoto = (files: R2Bucket, hash: string): Promise<R2ObjectBody | null> => files.get(nameOf(hash));

export async function missingPhotos(files: R2Bucket, hashes: string[]): Promise<string[]> {
  const unique = [...new Set(hashes)];
  const found = await Promise.all(unique.map((hash) => files.head(nameOf(hash))));
  return unique.filter((_, index) => !found[index]);
}

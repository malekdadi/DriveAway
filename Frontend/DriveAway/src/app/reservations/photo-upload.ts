/** Taille maximale envoyée : MySQL refuse par défaut les enregistrements de plus de 1 Mo. */
const MAX_BYTES = 700_000;

/** Réduit une photo de téléphone (souvent 3 à 8 Mo) en JPEG léger, assez net pour être lu. */
export async function shrinkPhoto(file: File): Promise<File> {
  let image: ImageBitmap;
  try {
    image = await createImageBitmap(file);
  } catch {
    throw new Error('« ' + file.name + ' » n’est pas une photo lisible (JPEG, PNG ou WEBP).');
  }
  const canvas = document.createElement('canvas');
  for (const [side, quality] of [
    [1600, 0.85],
    [1400, 0.7],
    [1000, 0.6],
  ]) {
    const ratio = Math.min(1, side / Math.max(image.width, image.height));
    canvas.width = Math.round(image.width * ratio);
    canvas.height = Math.round(image.height * ratio);
    canvas.getContext('2d')!.drawImage(image, 0, 0, canvas.width, canvas.height);
    const blob = await new Promise<Blob | null>((done) =>
      canvas.toBlob(done, 'image/jpeg', quality),
    );
    if (blob && blob.size <= MAX_BYTES)
      return new File([blob], file.name.replace(/\.\w+$/, '') + '.jpg', { type: 'image/jpeg' });
  }
  throw new Error('« ' + file.name + ' » est trop lourde.');
}

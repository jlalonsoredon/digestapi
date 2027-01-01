/** Los 14 de declaración obligatoria en la UE, con los mismos nombres y orden que en la app. */
export const ALLERGENS = [
  "GLUTEN", "CRUSTACEANS", "EGG", "FISH", "PEANUT", "SOY", "MILK", "NUTS", "CELERY", "MUSTARD", "SESAME", "SULPHITES", "LUPIN", "MOLLUSCS",
] as const;

export type Allergen = (typeof ALLERGENS)[number];

export const isAllergen = (value: unknown): value is Allergen => (ALLERGENS as readonly unknown[]).includes(value);

/** Sin repetir y en el orden de siempre. */
export function sortedAllergens(found: Iterable<Allergen>): Allergen[] {
  const set = new Set(found);
  return ALLERGENS.filter((allergen) => set.has(allergen));
}

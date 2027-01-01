import type { Allergen } from "./allergens";

/** Ingrediente como sale en la búsqueda y en la descarga. */
export interface PublicIngredient {
  id: string;
  name: string;
  /** El principal, el primero. */
  names: string[];
  classified: boolean;
  /** `none_linked`: el catálogo no le asocia ninguno, que no es «no contiene». `unchecked`: nadie lo ha mirado. */
  allergens: { state: "linked" | "none_linked" | "unchecked"; list: Allergen[] };
}

export const catalogIngredient = (id: string, name: string, names: string[], allergens: Allergen[]): PublicIngredient => ({
  id,
  name,
  names,
  classified: true,
  allergens: { state: allergens.length > 0 ? "linked" : "none_linked", list: allergens },
});

export const newIngredient = (id: string, name: string): PublicIngredient => ({
  id,
  name,
  names: [name],
  classified: false,
  allergens: { state: "unchecked", list: [] },
});

/** Parte del catálogo en la descarga, ya preparada al cargarlo. */
export const catalogFile = (version: string): string => `tables/catalog-${version}.json`;

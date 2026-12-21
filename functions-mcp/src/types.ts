/** A saved meal or saved item, flattened to what matching and logging need. */
export interface SavedFood {
  id: string;
  kind: "meal" | "item";
  name: string;
  calories: number;
  proteinG: number;
  carbsG: number | null;
  fatG: number | null;
  fiberG: number | null;
  defaultQuantity: number | null;
  defaultUnit: string | null;
  useCount: number;
}

/** One row of a logged meal. Mirrors MealItem in the Android app. */
export interface MealItem {
  name: string;
  quantity: number;
  unit: string;
  calories: number;
  proteinG: number;
  carbsG: number | null;
  fatG: number | null;
  fiberG: number | null;
  confidence: number;
}

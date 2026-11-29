import { useState, type FormEvent } from "react";
import { ApiError } from "../api/client";
import { adminApi } from "../api/endpoints";
import type { Product } from "../api/types";
import { Field } from "../components/Field";
import { ErrorMessage } from "../components/Status";
import { errorMessage } from "../hooks/useApi";

interface Props {
  product: Product;
  onSaved: (product: Product) => void;
  onCancel: () => void;
}

// Units to add or remove, not a new stock: the one shown here may be old, orders take units at any time
export function StockForm({ product, onSaved, onCancel }: Props) {
  const [delta, setDelta] = useState("");
  const [fieldError, setFieldError] = useState<string | undefined>(undefined);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const onSubmit = async (event: FormEvent) => {
    event.preventDefault();
    setBusy(true);
    setError(null);
    setFieldError(undefined);
    try {
      // NaN for an empty field: JSON sends it as null, product-service answers 400
      onSaved(await adminApi.adjustStock(product.id, delta.trim() === "" ? Number.NaN : Number(delta)));
    } catch (cause) {
      // 400 on the field; 409 when fewer units are left than removed
      if (cause instanceof ApiError && cause.fieldErrors.delta) {
        setFieldError(cause.fieldErrors.delta);
      } else {
        setError(errorMessage(cause));
      }
    } finally {
      setBusy(false);
    }
  };

  return (
    <form className="form form-wide" onSubmit={onSubmit} noValidate>
      <h3>Stock de « {product.name} »</h3>
      <p className="muted">{product.stock} unité(s) à l'affichage de la liste.</p>
      <ErrorMessage message={error} />
      <Field
        label="Unités à ajouter (négatif pour en retirer)"
        type="number"
        step={1}
        required
        value={delta}
        error={fieldError}
        onChange={(event) => setDelta(event.target.value)}
      />
      <div className="actions">
        <button type="submit" className="button button-primary" disabled={busy}>
          Ajuster le stock
        </button>
        <button type="button" className="button" disabled={busy} onClick={onCancel}>
          Annuler
        </button>
      </div>
    </form>
  );
}

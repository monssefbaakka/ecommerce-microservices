import { useEffect, useState } from "react";
import { Link, useLocation, useParams } from "react-router";
import { orderApi } from "../api/endpoints";
import type { Payment } from "../api/types";
import { PaymentForm } from "../components/PaymentForm";
import { OrderStatusBadge } from "../components/StatusBadge";
import { ErrorMessage, Loading, Notice } from "../components/Status";
import { formatDate, formatPrice } from "../format";
import { errorMessage, useApi } from "../hooks/useApi";

// order-service hears of an accepted payment through RabbitMQ, usually within a second
const POLL_INTERVAL_MS = 1000;
const MAX_POLLS = 15;

export function OrderPage() {
  const id = Number(useParams().id);
  // Set by the cart page right after "Commander"
  const placed = (useLocation().state as { placed?: boolean } | null)?.placed === true;
  const order = useApi(() => orderApi.get(id), [id]);
  const [lastPayment, setLastPayment] = useState<Payment | null>(null);
  const [cancelling, setCancelling] = useState(false);
  const [cancelled, setCancelled] = useState(false);
  const [cancelError, setCancelError] = useState<string | null>(null);

  const [polls, setPolls] = useState(0);
  const accepted = lastPayment?.status === "SUCCEEDED";
  // Paid, but the order does not say so yet
  const waiting = accepted && order.data?.status === "PENDING";
  const { reload } = order;

  useEffect(() => {
    if (!waiting || polls >= MAX_POLLS) {
      return;
    }
    const timer = setTimeout(() => {
      setPolls((n) => n + 1);
      reload();
    }, POLL_INTERVAL_MS);
    return () => clearTimeout(timer);
  }, [waiting, polls, reload]);

  // The units go back to the stock a moment later. 409 once paid, or already cancelled
  const onCancel = async () => {
    if (!window.confirm("Annuler cette commande ? Les articles seront remis en stock.")) {
      return;
    }
    setCancelling(true);
    setCancelError(null);
    try {
      await orderApi.cancel(id);
      setCancelled(true);
    } catch (cause) {
      setCancelError(errorMessage(cause));
    } finally {
      setCancelling(false);
      order.reload();
    }
  };

  if (order.loading && !order.data) {
    return <Loading />;
  }
  if (!order.data) {
    return (
      <>
        <ErrorMessage message={order.error} onRetry={order.reload} />
        <Link to="/orders">← Mes commandes</Link>
      </>
    );
  }

  const { status, items, total, totalQuantity, createdAt } = order.data;

  return (
    <section>
      <p>
        <Link to="/orders">← Mes commandes</Link>
      </p>
      <h1>
        Commande n°{id} <OrderStatusBadge status={status} />
      </h1>
      <p className="muted">Passée le {formatDate(createdAt)}</p>

      {placed && status === "PENDING" && !lastPayment && (
        <Notice tone="success">Commande enregistrée, les articles sont réservés. Il ne reste qu'à la payer.</Notice>
      )}
      {cancelled && status === "CANCELLED" && (
        <Notice tone="success">Commande annulée, les articles retournent en stock.</Notice>
      )}
      {accepted && status !== "CANCELLED" && (
        <Notice tone="success">
          Paiement accepté pour la carte se terminant par {lastPayment.cardLast4}. Merci !
          {waiting &&
            (polls < MAX_POLLS
              ? " Mise à jour de la commande…"
              : " La commande sera mise à jour sous peu, inutile de payer à nouveau.")}
        </Notice>
      )}
      {(lastPayment?.status === "REFUNDED" || (accepted && status === "CANCELLED")) && (
        <Notice tone="warning">La commande a été annulée entre-temps : le paiement est remboursé.</Notice>
      )}
      {(lastPayment?.status === "FAILED" || lastPayment?.status === "INITIATED") && (
        <Notice tone="warning">Le paiement n'a pas abouti. Consulte « Mes paiements » avant de réessayer.</Notice>
      )}
      {lastPayment?.status === "DECLINED" && (
        <Notice tone="warning">
          Paiement refusé pour la carte se terminant par {lastPayment.cardLast4}. La commande attend toujours son
          paiement : essaie une autre carte.
        </Notice>
      )}

      <div className="detail">
        <div className="table-wrapper">
          <table>
            <thead>
              <tr>
                <th>Produit</th>
                <th className="number">Prix unitaire</th>
                <th className="number">Quantité</th>
                <th className="number">Sous-total</th>
              </tr>
            </thead>
            <tbody>
              {items.map((item, index) => (
                // productId is null once the product is deleted from the catalog: the line keeps its name
                <tr key={item.productId ?? `deleted-${index}`}>
                  <td>
                    {item.productId ? <Link to={`/products/${item.productId}`}>{item.productName}</Link> : item.productName}
                  </td>
                  <td className="number">{formatPrice(item.unitPrice)}</td>
                  <td className="number">{item.quantity}</td>
                  <td className="number">{formatPrice(item.subtotal)}</td>
                </tr>
              ))}
            </tbody>
            <tfoot>
              <tr>
                <th colSpan={2}>Total</th>
                <th className="number">{totalQuantity}</th>
                <th className="number price">{formatPrice(total)}</th>
              </tr>
            </tfoot>
          </table>
        </div>
        {status === "PENDING" && !waiting && (
          <aside className="card">
            <h2>Paiement</h2>
            <p className="price">{formatPrice(total)}</p>
            <PaymentForm orderId={id} onPayment={setLastPayment} />
            <div className="order-cancel">
              <ErrorMessage message={cancelError} />
              <button type="button" className="button button-danger" disabled={cancelling} onClick={onCancel}>
                {cancelling ? "Annulation…" : "Annuler la commande"}
              </button>
              {/* orders.pending-expiry.timeout of order-service, 30 minutes unless changed */}
              <p className="muted">Sans paiement, la commande est annulée d'elle-même au bout de 30 minutes.</p>
            </div>
          </aside>
        )}
      </div>
    </section>
  );
}

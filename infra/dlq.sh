#!/bin/sh
# The dead letter queues of RabbitMQ: the events a service failed to handle 5 times (see docs/dead-letter-queues.md).
#
#   ./dlq.sh list                                       # how many events in each one
#   ./dlq.sh show product-service.order-cancelled       # its first 10 events, left where they are
#   ./dlq.sh replay product-service.order-cancelled     # gives all of them back to the service
#
# The queue is named with or without ".dlq". Works on the ecommerce-rabbitmq container, on a laptop or on the server.
#
# A replay is a shovel of RabbitMQ, the "Move messages" of its management UI: an event leaves the dead letter queue
# once the broker has it in the other one, so none is lost if this script or the broker stops half way. It keeps its
# id: a service that had handled it already skips it. It goes to this service only, not to the other readers.
set -eu

container=${RABBITMQ_CONTAINER:-ecommerce-rabbitmq}

ctl() {
  docker exec "$container" rabbitmqctl --quiet "$@"
}

usage() {
  sed -n '4,6s/^#  *//p' "$0" >&2
  exit 2
}

# The number of messages of one queue, nothing if it does not exist
count() {
  ctl list_queues --no-table-headers name messages | awk -v queue="$1" '$1 == queue { print $2 }'
}

command=${1:-}
queue=${2:-}
queue=${queue%.dlq}

case "$command" in
  list)
    ctl list_queues --no-table-headers name messages | awk '$1 ~ /\.dlq$/ { print $2 "\t" $1 }' | sort -k2
    exit 0
    ;;
  show | replay)
    [ -n "$queue" ] || usage
    ;;
  *)
    usage
    ;;
esac

# Also what makes the name safe to write into the JSON and the URL below: it is one RabbitMQ knows, of our own queues
case "$queue" in
  *[!a-z.-]*) echo "No queue $queue" >&2; exit 1 ;;
esac
waiting=$(count "$queue.dlq")
if [ -z "$waiting" ] || [ -z "$(count "$queue")" ]; then
  echo "No queue $queue with a dead letter queue $queue.dlq: see ./dlq.sh list" >&2
  exit 1
fi

if [ "$command" = show ]; then
  # Read, then put back at their place. The account is the one the container was created with
  # shellcheck disable=SC2016  # expanded in the container
  docker exec -e QUEUE="$queue.dlq" "$container" sh -c '
    auth=$(printf "%s:%s" "$RABBITMQ_DEFAULT_USER" "$RABBITMQ_DEFAULT_PASS" | base64 | tr -d "\n")
    wget -q -O - --header "Authorization: Basic $auth" --header "Content-Type: application/json" \
      --post-data "{\"count\": 10, \"ackmode\": \"ack_requeue_true\", \"encoding\": \"auto\"}" \
      "http://127.0.0.1:15672/api/queues/%2F/$QUEUE/get"'
  echo
  exit 0
fi

if [ "$waiting" -eq 0 ]; then
  echo "$queue.dlq is empty"
  exit 0
fi

# Moves the messages there now ("queue-length"), then deletes itself: one that fails again and comes back is not
# taken in a loop
ctl set_parameter shovel "replay-$queue" "{
  \"src-protocol\": \"amqp091\", \"src-uri\": \"amqp:///%2F\", \"src-queue\": \"$queue.dlq\",
  \"dest-protocol\": \"amqp091\", \"dest-uri\": \"amqp:///%2F\", \"dest-queue\": \"$queue\",
  \"ack-mode\": \"on-confirm\", \"src-delete-after\": \"queue-length\"}" > /dev/null

tries=0
while ctl list_parameters --no-table-headers | grep -qF "replay-$queue"; do
  tries=$((tries + 1))
  if [ "$tries" -ge 60 ]; then
    echo "Still moving the events of $queue.dlq: ./dlq.sh list tells how many are left" >&2
    exit 1
  fi
  sleep 1
done

echo "$waiting event(s) of $queue.dlq given back to $queue"
echo "One that fails again is back in $queue.dlq after its 5 attempts, about 15 s: ./dlq.sh list"

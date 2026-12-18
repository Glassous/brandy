// Run explicitly after validating existing indexes, query plans and a restorable backup.
// This script does not modify records or create unique indexes.
const indexSpecs = [
  ['users', { username: 1 }],
  ['users', { email: 1 }],
  ['disk_items', { user_id: 1, parent_id: 1 }],
  ['disk_items', { group_id: 1, parent_id: 1 }],
  ['friends', { user_id: 1, friend_id: 1 }],
  ['friend_requests', { receiver_id: 1, status: 1 }],
  ['messages', { group_id: 1, created_at: 1 }],
  ['messages', { sender_id: 1, receiver_id: 1, created_at: 1 }],
];
for (const [collection, keys] of indexSpecs) {
  const target = db.getCollection(collection);
  const indexes = db.getCollectionInfos({ name: collection }).length ? target.getIndexes() : [];
  const existing = indexes.find(index => JSON.stringify(index.key) === JSON.stringify(keys));
  print(`${collection}: ${existing ? existing.name + ' (existing; inspect options)' : target.createIndex(keys)}`);
}

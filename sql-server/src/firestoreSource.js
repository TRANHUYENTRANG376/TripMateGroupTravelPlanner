'use strict';

/** Bọc Firestore Admin SDK thành 3 thao tác mà Mirror cần (test thay bằng bản giả). Chỉ ĐỌC. */
function firestoreSource(firestore, retryMillis = 30_000) {
  const ref = (name, group) => (group ? firestore.collectionGroup(name) : firestore.collection(name));
  const toDoc = (snapshot) => ({ path: snapshot.ref.path, data: snapshot.data() });

  return {
    async get(path) {
      const snapshot = await firestore.doc(path).get();
      return snapshot.exists ? toDoc(snapshot) : null;
    },
    async list(name, group) {
      return (await ref(name, group).get()).docs.map(toDoc);
    },
    watch(name, group, onChange, onError) {
      const attach = () =>
        ref(name, group).onSnapshot(
          (snapshot) => {
            for (const change of snapshot.docChanges()) onChange(change.type, toDoc(change.doc));
          },
          (error) => {
            onError(error);
            setTimeout(attach, retryMillis).unref();
          },
        );
      attach();
    },
  };
}

module.exports = { firestoreSource };

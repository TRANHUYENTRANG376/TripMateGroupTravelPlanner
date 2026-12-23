'use strict';

/** Yêu cầu "Authorization: Bearer <Firebase ID token>". Sai hoặc thiếu -> 401. Không log token. */
function requireAuth(verifyIdToken) {
  return async (req, res, next) => {
    const match = /^Bearer\s+(\S+)$/i.exec(req.headers.authorization || '');
    if (!match) return res.status(401).json({ error: 'unauthorized' });
    try {
      const decoded = await verifyIdToken(match[1]);
      req.uid = decoded.uid;
    } catch {
      return res.status(401).json({ error: 'unauthorized' });
    }
    return next();
  };
}

module.exports = { requireAuth };

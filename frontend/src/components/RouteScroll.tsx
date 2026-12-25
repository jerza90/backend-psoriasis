import { useLayoutEffect, useRef } from 'react';
import { useLocation, useNavigationType } from 'react-router-dom';

export default function RouteScroll() {
  const { key, pathname, hash } = useLocation();
  const navigationType = useNavigationType();
  const current = useRef<{ key: string; pathname: string; hash: string } | null>(null);
  const positions = useRef(new Map<string, number>());

  useLayoutEffect(() => {
    const browserRestoration = window.history.scrollRestoration;
    window.history.scrollRestoration = 'manual';

    const remember = () => {
      if (current.current) positions.current.set(current.current.key, window.scrollY);
    };
    window.addEventListener('scroll', remember, { passive: true });
    return () => {
      window.removeEventListener('scroll', remember);
      window.history.scrollRestoration = browserRestoration;
    };
  }, []);

  useLayoutEffect(() => {
    const previous = current.current;
    current.current = { key, pathname, hash };

    const saved = navigationType === 'POP' ? positions.current.get(key) : undefined;
    if (saved !== undefined) {
      window.scrollTo({ top: saved, behavior: 'instant' });
    } else if (hash) {
      const target = document.getElementById(hash.slice(1));
      target?.scrollIntoView({ behavior: 'instant' });
    } else if (previous && (previous.pathname !== pathname || previous.hash)) {
      window.scrollTo({ top: 0, behavior: 'instant' });
    }
    positions.current.set(key, window.scrollY);
  }, [key, pathname, hash, navigationType]);

  return null;
}

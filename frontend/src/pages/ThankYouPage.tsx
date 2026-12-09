import { useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Check, Download, BookOpen, Loader } from 'lucide-react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import Topbar from '../components/Topbar';
import Footer from '../components/Footer';
import ScrollReveal from '../components/ScrollReveal';
import { getApiBaseUrl } from '../config/apiBase';
import { clearCheckoutDraft } from '../utils/checkoutDraft';

const API = getApiBaseUrl();

export default function ThankYouPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const sessionId = getLastQueryParam(searchParams, 'session_id');
  const billCode = getLastQueryParam(searchParams, 'billcode');
  const statusId = getLastQueryParam(searchParams, 'status_id');
  const [verified, setVerified] = useState(false);
  const [checking, setChecking] = useState(!!sessionId || !!billCode);
  const [requesting, setRequesting] = useState(false);
  const pollRef = useRef<ReturnType<typeof setInterval> | null>(null);

  useEffect(() => {
    if (!sessionId) return;
    let cancelled = false;
    fetch(`${API}/api/checkout/session/${sessionId}`)
      .then(res => res.text().then((text) => (text ? safeParseJson(text) : {})))
      .then(session => {
        if (!cancelled && session.paymentStatus === 'paid') {
          setVerified(true);
          clearCheckoutDraft();
        }
      })
      .catch(() => {})
      .finally(() => {
        if (!cancelled) setChecking(false);
      });
    return () => { cancelled = true; };
  }, [sessionId]);

  useEffect(() => {
    if (!billCode || billCode.includes('{') || billCode.includes('}')) {
      setChecking(false);
      return;
    }
    if (statusId === '3') {
      navigate(`/payment-failed?${searchParams.toString()}`, { replace: true });
      return;
    }

    let attempts = 0;
    const maxAttempts = 10;

    const poll = async () => {
      try {
        const res = await fetch(`${API}/api/payment/toyyipay-status?billCode=${billCode}`);
        const data = await res.json();
        if (data.paymentStatus === 'paid') {
          setVerified(true);
          clearCheckoutDraft();
          setChecking(false);
          return true;
        }
      } catch {}
      return false;
    };

    poll().then(done => {
      attempts += 1;
      if (!done && attempts >= maxAttempts) {
        navigate(`/payment-timeout?${searchParams.toString()}`, { replace: true });
      }
    });
    const id = setInterval(async () => {
      const done = await poll();
      attempts += 1;
      if (done) {
        clearInterval(id);
      } else if (attempts >= maxAttempts) {
        clearInterval(id);
        navigate(`/payment-timeout?${searchParams.toString()}`, { replace: true });
      }
    }, 3000);
    pollRef.current = id;

    return () => {
      clearInterval(pollRef.current ?? undefined);
    };
  }, [billCode, statusId]);

  const handleDownload = async () => {
    if (requesting) return;
    setRequesting(true);
    try {
      let url: string | null = null;
      if (sessionId) {
        const res = await fetch(`${API}/api/checkout/session/${sessionId}/request-download`, { method: 'POST' });
        const data = await readJsonSafe(res);
        url = data.downloadUrl;
      } else if (billCode) {
        const res = await fetch(`${API}/api/payment/toyyipay-download?billCode=${billCode}`, { method: 'POST' });
        const data = await readJsonSafe(res);
        url = `${API}/api/ebook/download/${data.downloadUrl}`;
      }
      if (url) window.location.href = url;
    } catch {
    } finally {
      setRequesting(false);
    }
  };

  const nextSteps = [
    t('thankYou.nextSteps.items.0'),
    t('thankYou.nextSteps.items.1'),
    t('thankYou.nextSteps.items.2'),
    t('thankYou.nextSteps.items.3'),
  ];

  return (
    <div className="min-h-screen">
      <Topbar />

      <section className="container-main pt-20 pb-16">
        <div className="max-w-[560px] mx-auto">
          <div className="text-center animate-fade-up">
            <div className={`inline-flex items-center justify-center w-20 h-20 rounded-full mb-6 shadow-lg ${verified ? 'gradient-green shadow-green/20' : 'bg-amber-500 shadow-amber-500/20'}`}>
              {verified ? <Check size={40} className="text-white" /> : <Loader size={40} className="text-white animate-spin" />}
            </div>

            <h1 className="clamp-heading-md mb-3">
              {verified ? t('thankYou.heading') : t('thankYou.verifyingHeading')}
            </h1>
            <p className="text-muted text-lg mb-10 leading-relaxed">
              {verified ? t('thankYou.subtitle') : t('thankYou.verifyingSubtitle')}
            </p>

            {checking ? (
              <div className="mb-12 flex items-center justify-center gap-2 text-muted">
                <Loader size={18} className="animate-spin" />
                {t('thankYou.verifying')}
              </div>
            ) : verified ? (
              <button
                onClick={handleDownload}
                disabled={requesting}
                className="button-base button-primary gap-2 text-lg mb-12 w-full sm:w-auto justify-center shadow-lg shadow-green/20"
              >
                {requesting ? (
                  <Loader size={20} className="animate-spin" />
                ) : (
                  <Download size={20} />
                )}
                {t('thankYou.downloadCta')}
              </button>
            ) : (
              <div className="glass-card rounded-xl p-6 mb-12 text-center">
                <p className="text-muted text-sm">{t('thankYou.emailNotice')}</p>
              </div>
            )}
          </div>

          <ScrollReveal delay={150}>
            <div className="glass-card rounded-xl p-7">
              <h2 className="font-bold text-xs text-muted uppercase tracking-widest mb-5">
                {t('thankYou.nextSteps.title')}
              </h2>
              <ol className="space-y-4">
                {nextSteps.map((step, i) => (
                  <li key={i} className="flex items-start gap-3 text-sm text-muted leading-relaxed">
                    <span className="w-7 h-7 rounded-full gradient-green flex items-center justify-center shrink-0 text-xs font-bold text-white">
                      {i + 1}
                    </span>
                    {step}
                  </li>
                ))}
              </ol>
            </div>
          </ScrollReveal>

          <div className="flex flex-col sm:flex-row gap-3 justify-center mt-8 animate-fade-up [animation-delay:0.2s]">
            <Link to="/products" className="button-base button-secondary gap-2">
              <BookOpen size={18} />
              {t('thankYou.secondaryCta.products')}
            </Link>
            <Link to="/checklist" className="button-base button-secondary gap-2">
              {t('thankYou.secondaryCta.checklist')}
            </Link>
          </div>
        </div>
      </section>

      <Footer />
    </div>
  );
}

async function readJsonSafe(response: Response): Promise<any> {
  const text = await response.text();
  return text ? safeParseJson(text) : {};
}

function safeParseJson(text: string): any {
  try {
    return JSON.parse(text);
  } catch {
    return {};
  }
}

function getLastQueryParam(params: URLSearchParams, key: string): string | null {
  const values = params.getAll(key).filter(value => value && !value.includes('{') && !value.includes('}'));
  return values.length ? values[values.length - 1] : null;
}

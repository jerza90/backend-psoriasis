import { Clock, RefreshCcw, ArrowLeft } from 'lucide-react';
import { Link } from 'react-router-dom';
import Topbar from '../components/Topbar';
import Footer from '../components/Footer';

export default function PaymentTimeoutPage() {
  return (
    <div className="min-h-screen">
      <Topbar />
      <section className="container-main pt-20 pb-16">
        <div className="max-w-[560px] mx-auto text-center animate-fade-up">
          <div className="inline-flex items-center justify-center w-20 h-20 rounded-full bg-amber-500 mb-6 shadow-lg shadow-amber-500/20">
            <Clock size={40} className="text-white" />
          </div>
          <h1 className="clamp-heading-md mb-3">Payment still being confirmed</h1>
          <p className="text-muted text-lg mb-8 leading-relaxed">
            We have not received a confirmed payment yet. No ebook has been released or charged by this page.
            If you left your bank page or the payment failed, you can safely try again.
          </p>
          <div className="glass-card rounded-xl p-6 mb-8 text-left">
            <p className="font-semibold mb-2">What to do next</p>
            <ol className="list-decimal pl-5 space-y-2 text-sm text-muted">
              <li>Check your bank app for the actual payment result.</li>
              <li>If there is no successful payment, return to checkout and try again.</li>
              <li>Use the same email address so we can match your order.</li>
            </ol>
          </div>
          <div className="flex flex-col sm:flex-row gap-3 justify-center">
            <Link to="/checkout?resume=1" className="button-base button-primary gap-2 justify-center">
              <RefreshCcw size={18} />
              Try payment again
            </Link>
            <Link to="/" className="button-base button-secondary gap-2 justify-center">
              <ArrowLeft size={18} />
              Return home
            </Link>
          </div>
        </div>
      </section>
      <Footer />
    </div>
  );
}

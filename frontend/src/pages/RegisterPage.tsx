import { useState } from "react";
import type { FormEvent } from "react";
import { Link, useNavigate } from "react-router-dom";
import { useAuth } from "../auth/AuthContext";
import { toApiError } from "../api/client";
import { ErrorMessage } from "../components/ErrorMessage";

export function RegisterPage() {
  const { register } = useAuth();
  const navigate = useNavigate();

  // One state object for the whole form instead of three separate useState calls.
  const [form, setForm] = useState({ fullName: "", email: "", password: "" });
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  /**
   * One handler for all inputs: the input's `name` attribute says which field to change.
   * `[e.target.name]: value` is a "computed property name"; `...form` copies the old values first.
   */
  const handleChange = (e: React.ChangeEvent<HTMLInputElement>) =>
    setForm({ ...form, [e.target.name]: e.target.value });

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault();
    if (form.password.length < 6) {
      setError("Password must be at least 6 characters"); // quick client-side check; the server checks too
      return;
    }
    setError(null);
    setSubmitting(true);
    try {
      await register(form.fullName, form.email, form.password);
      navigate("/", { replace: true });
    } catch (e) {
      setError(toApiError(e).message);
      setSubmitting(false);
    }
  };

  return (
    <div className="mx-auto max-w-sm">
      <h1 className="mb-6 text-2xl font-bold text-slate-900">Create your account</h1>
      <form onSubmit={handleSubmit} className="card space-y-4 p-6">
        {error && <ErrorMessage error={error} />}
        <div>
          <label htmlFor="fullName" className="label">
            Full name
          </label>
          <input id="fullName" name="fullName" required className="input" value={form.fullName} onChange={handleChange} />
        </div>
        <div>
          <label htmlFor="email" className="label">
            E-mail
          </label>
          <input
            id="email"
            name="email"
            type="email"
            required
            autoComplete="email"
            className="input"
            value={form.email}
            onChange={handleChange}
          />
        </div>
        <div>
          <label htmlFor="password" className="label">
            Password (min. 6 characters)
          </label>
          <input
            id="password"
            name="password"
            type="password"
            required
            minLength={6}
            autoComplete="new-password"
            className="input"
            value={form.password}
            onChange={handleChange}
          />
        </div>
        <button type="submit" disabled={submitting} className="btn-primary w-full">
          {submitting ? "Creating account..." : "Sign up"}
        </button>
        <p className="text-center text-sm text-slate-500">
          Already registered?{" "}
          <Link to="/login" className="font-medium text-indigo-600 hover:underline">
            Log in
          </Link>
        </p>
      </form>
    </div>
  );
}

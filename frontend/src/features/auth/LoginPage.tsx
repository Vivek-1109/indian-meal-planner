import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { Link } from "react-router";
import { z } from "zod";
import { apiClient, applyServerFieldErrors, unwrap } from "../../api/client";
import { STRINGS } from "../../lib/strings";
import { useAuth } from "./AuthContext";

const loginSchema = z.object({
  email: z.string().trim().email("Enter a valid email address"),
  password: z.string().min(1, "Password is required"),
});

type LoginFormValues = z.infer<typeof loginSchema>;

export function LoginPage() {
  const { loginSuccess } = useAuth();
  const [formError, setFormError] = useState<string | null>(null);

  const {
    register,
    handleSubmit,
    setError,
    formState: { errors, isSubmitting },
  } = useForm<LoginFormValues>({
    resolver: zodResolver(loginSchema),
  });

  const onSubmit = async (values: LoginFormValues) => {
    setFormError(null);
    try {
      const auth = unwrap(await apiClient.POST("/api/v1/auth/login", { body: values }));
      await loginSuccess(auth);
    } catch (err) {
      const remaining = applyServerFieldErrors(err, setError);
      if (remaining) {
        setFormError(remaining);
      }
    }
  };

  return (
    <div className="flex min-h-screen flex-col justify-center bg-stone-50 px-4 py-8">
      <main className="mx-auto w-full max-w-md rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
        <p className="text-sm font-bold text-amber-800">{STRINGS.appName}</p>
        <h1 className="mt-1 text-2xl font-bold text-stone-900">{STRINGS.auth.loginTitle}</h1>
        <p className="mt-1 text-sm text-stone-600">{STRINGS.auth.loginSubtitle}</p>

        <form onSubmit={handleSubmit(onSubmit)} noValidate className="mt-6 space-y-4">
          {formError && (
            <div role="alert" className="rounded-xl border border-rose-200 bg-rose-50 p-3 text-sm text-rose-900">
              {formError}
            </div>
          )}

          <div>
            <label htmlFor="login-email" className="block text-sm font-medium text-stone-800">
              {STRINGS.auth.emailLabel}
            </label>
            <input
              id="login-email"
              type="email"
              autoComplete="email"
              aria-invalid={Boolean(errors.email)}
              aria-describedby={errors.email ? "login-email-error" : undefined}
              {...register("email")}
              className="mt-1.5 w-full rounded-xl border border-stone-300 px-3.5 py-2.5 text-base text-stone-900"
            />
            {errors.email && (
              <p id="login-email-error" className="mt-1 text-xs font-medium text-rose-700">
                {errors.email.message}
              </p>
            )}
          </div>

          <div>
            <label htmlFor="login-password" className="block text-sm font-medium text-stone-800">
              {STRINGS.auth.passwordLabel}
            </label>
            <input
              id="login-password"
              type="password"
              autoComplete="current-password"
              aria-invalid={Boolean(errors.password)}
              aria-describedby={errors.password ? "login-password-error" : undefined}
              {...register("password")}
              className="mt-1.5 w-full rounded-xl border border-stone-300 px-3.5 py-2.5 text-base text-stone-900"
            />
            {errors.password && (
              <p id="login-password-error" className="mt-1 text-xs font-medium text-rose-700">
                {errors.password.message}
              </p>
            )}
          </div>

          <button
            type="submit"
            disabled={isSubmitting}
            className="mt-2 min-h-12 w-full rounded-xl bg-amber-700 px-4 py-3 text-base font-semibold text-white hover:bg-amber-800 disabled:opacity-60"
          >
            {isSubmitting ? STRINGS.common.loading : STRINGS.auth.loginButton}
          </button>
        </form>

        <p className="mt-5 text-center text-sm text-stone-700">
          <Link to="/register" className="font-semibold text-amber-800 underline underline-offset-4">
            {STRINGS.auth.needAccount}
          </Link>
        </p>
      </main>
    </div>
  );
}


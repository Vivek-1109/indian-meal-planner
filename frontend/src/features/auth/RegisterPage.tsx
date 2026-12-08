import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { Link } from "react-router";
import { z } from "zod";
import { apiClient, applyServerFieldErrors, unwrap } from "../../api/client";
import { STRINGS } from "../../lib/strings";
import { useAuth } from "./AuthContext";

const registerSchema = z.object({
  fullName: z.string().trim().min(2, "Full name must be at least 2 characters").max(120),
  email: z.string().trim().email("Enter a valid email address"),
  password: z.string().min(8, "Password must be at least 8 characters").max(128),
});

type RegisterFormValues = z.infer<typeof registerSchema>;

export function RegisterPage() {
  const { loginSuccess } = useAuth();
  const [formError, setFormError] = useState<string | null>(null);

  const {
    register,
    handleSubmit,
    setError,
    formState: { errors, isSubmitting },
  } = useForm<RegisterFormValues>({
    resolver: zodResolver(registerSchema),
  });

  const onSubmit = async (values: RegisterFormValues) => {
    setFormError(null);
    try {
      const auth = unwrap(await apiClient.POST("/api/v1/auth/register", { body: values }));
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
        <h1 className="mt-1 text-2xl font-bold text-stone-900">{STRINGS.auth.registerTitle}</h1>
        <p className="mt-1 text-sm text-stone-600">{STRINGS.auth.registerSubtitle}</p>

        <form onSubmit={handleSubmit(onSubmit)} noValidate className="mt-6 space-y-4">
          {formError && (
            <div role="alert" className="rounded-xl border border-rose-200 bg-rose-50 p-3 text-sm text-rose-900">
              {formError}
            </div>
          )}

          <div>
            <label htmlFor="register-fullName" className="block text-sm font-medium text-stone-800">
              {STRINGS.auth.fullNameLabel}
            </label>
            <input
              id="register-fullName"
              type="text"
              autoComplete="name"
              aria-invalid={Boolean(errors.fullName)}
              aria-describedby={errors.fullName ? "register-fullName-error" : undefined}
              {...register("fullName")}
              className="mt-1.5 w-full rounded-xl border border-stone-300 px-3.5 py-2.5 text-base text-stone-900"
            />
            {errors.fullName && (
              <p id="register-fullName-error" className="mt-1 text-xs font-medium text-rose-700">
                {errors.fullName.message}
              </p>
            )}
          </div>

          <div>
            <label htmlFor="register-email" className="block text-sm font-medium text-stone-800">
              {STRINGS.auth.emailLabel}
            </label>
            <input
              id="register-email"
              type="email"
              autoComplete="email"
              aria-invalid={Boolean(errors.email)}
              aria-describedby={errors.email ? "register-email-error" : undefined}
              {...register("email")}
              className="mt-1.5 w-full rounded-xl border border-stone-300 px-3.5 py-2.5 text-base text-stone-900"
            />
            {errors.email && (
              <p id="register-email-error" className="mt-1 text-xs font-medium text-rose-700">
                {errors.email.message}
              </p>
            )}
          </div>

          <div>
            <label htmlFor="register-password" className="block text-sm font-medium text-stone-800">
              {STRINGS.auth.passwordLabel}
            </label>
            <input
              id="register-password"
              type="password"
              autoComplete="new-password"
              aria-invalid={Boolean(errors.password)}
              aria-describedby={errors.password ? "register-password-error" : undefined}
              {...register("password")}
              className="mt-1.5 w-full rounded-xl border border-stone-300 px-3.5 py-2.5 text-base text-stone-900"
            />
            {errors.password && (
              <p id="register-password-error" className="mt-1 text-xs font-medium text-rose-700">
                {errors.password.message}
              </p>
            )}
          </div>

          <button
            type="submit"
            disabled={isSubmitting}
            className="mt-2 min-h-12 w-full rounded-xl bg-amber-700 px-4 py-3 text-base font-semibold text-white hover:bg-amber-800 disabled:opacity-60"
          >
            {isSubmitting ? STRINGS.common.loading : STRINGS.auth.registerButton}
          </button>
        </form>

        <p className="mt-5 text-center text-sm text-stone-700">
          <Link to="/login" className="font-semibold text-amber-800 underline underline-offset-4">
            {STRINGS.auth.haveAccount}
          </Link>
        </p>
      </main>
    </div>
  );
}


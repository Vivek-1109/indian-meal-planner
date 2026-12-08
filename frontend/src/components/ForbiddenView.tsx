import { ShieldAlert } from "lucide-react";
import { Link } from "react-router";
import { STRINGS } from "../lib/strings";

export function ForbiddenView() {
  return (
    <section className="mx-auto my-8 max-w-md rounded-2xl border border-rose-200 bg-white p-6 text-center shadow-sm">
      <ShieldAlert className="mx-auto mb-3 h-10 w-10 text-rose-700" aria-hidden="true" />
      <h1 className="text-xl font-semibold text-stone-900">{STRINGS.settings.forbiddenTitle}</h1>
      <p className="mt-2 text-sm text-stone-700">{STRINGS.settings.forbiddenMessage}</p>
      <Link
        to="/"
        className="mt-5 inline-flex min-h-11 items-center justify-center rounded-xl bg-amber-700 px-5 py-2.5 text-sm font-semibold text-white hover:bg-amber-800"
      >
        {STRINGS.settings.backHome}
      </Link>
    </section>
  );
}


import Link from "next/link";

export default function NotFound() {
  return (
    <div className="grid min-h-screen place-items-center text-center">
      <div>
        <h1 className="text-xl font-semibold">Page not found</h1>
        <Link className="mt-3 inline-block text-sm text-primary" href="/">Back to Nexora</Link>
      </div>
    </div>
  );
}

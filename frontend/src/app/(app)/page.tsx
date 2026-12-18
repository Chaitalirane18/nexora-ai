"use client";

import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { useMe } from "@/lib/hooks";

/** Sends each role to the first screen it is allowed to see. */
export default function Home() {
  const router = useRouter();
  const { data } = useMe();
  useEffect(() => {
    if (data) router.replace(data.permissions.includes("DASHBOARD_READ") ? "/dashboard" : "/customers");
  }, [data, router]);
  return null;
}

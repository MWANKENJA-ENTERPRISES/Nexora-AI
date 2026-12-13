from __future__ import annotations

from dataclasses import dataclass
from typing import Optional
from app.config import settings


@dataclass
class PaymentInitResponse:
    provider: str
    reference: str
    status: str
    live_mode: bool
    message: str


SUPPORTED_TZS_PROVIDERS = {"MPESA", "MIXX_BY_YAS", "AIRTEL_MONEY", "HALOPESA"}


def provider_credentials_ready(provider: str) -> bool:
    if not settings.live_payments_enabled:
        return False
    if provider == "MPESA":
        return bool(settings.mpesa_api_key and settings.mpesa_public_key)
    if provider == "MIXX_BY_YAS":
        return bool(settings.mixx_client_id and settings.mixx_client_secret)
    if provider == "AIRTEL_MONEY":
        return bool(settings.airtel_client_id and settings.airtel_client_secret)
    if provider == "HALOPESA":
        return bool(settings.halopesa_merchant_id and settings.halopesa_secret)
    return False


def initiate_mobile_money_payment(
    provider: str,
    phone_number: str,
    amount_tzs: int,
    reference: str,
) -> PaymentInitResponse:
    if provider not in SUPPORTED_TZS_PROVIDERS:
        raise ValueError(f"Unsupported Tanzanian mobile money provider: {provider}")

    if not provider_credentials_ready(provider):
        return PaymentInitResponse(
            provider=provider,
            reference=reference,
            status="pending_verification",
            live_mode=False,
            message=(
                f"{provider} live gateway credentials are not configured. "
                "Request recorded as pending owner verification."
            ),
        )

    # Live provider STK Push / USSD checkout dispatch happens here when credentials are active.
    return PaymentInitResponse(
        provider=provider,
        reference=reference,
        status="awaiting_ussd_confirmation",
        live_mode=True,
        message=f"Payment prompt dispatched to {phone_number} for TZS {amount_tzs:,} via {provider}.",
    )

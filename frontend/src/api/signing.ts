import { apiRequest } from './http'

/** Organization package signing policy (V2.1). */
export interface SigningPolicy {
  required: boolean
  allowedPublishers: string[]
}

export function getSigningPolicy(): Promise<SigningPolicy> {
  return apiRequest<SigningPolicy>('/api/v1/settings/package-signing')
}

export function updateSigningPolicy(policy: SigningPolicy): Promise<SigningPolicy> {
  return apiRequest<SigningPolicy>('/api/v1/settings/package-signing', {
    method: 'PUT',
    body: JSON.stringify(policy),
  })
}

/** A registered publisher public key (Base64 X.509 SubjectPublicKeyInfo). */
export interface RegisteredPublisherKey {
  publisherId: string
  publicKey: string
  registeredAt: string
  registeredBy: string
}

export function listPublisherKeys(): Promise<RegisteredPublisherKey[]> {
  return apiRequest<RegisteredPublisherKey[]>('/api/v1/settings/publisher-keys')
}

export function registerPublisherKey(
  publisherId: string,
  publicKey: string,
): Promise<RegisteredPublisherKey> {
  return apiRequest<RegisteredPublisherKey>(
    `/api/v1/settings/publisher-keys/${encodeURIComponent(publisherId)}`,
    {
      method: 'PUT',
      body: JSON.stringify({ publicKey }),
    },
  )
}

export function deletePublisherKey(publisherId: string): Promise<void> {
  return apiRequest<void>(`/api/v1/settings/publisher-keys/${encodeURIComponent(publisherId)}`, {
    method: 'DELETE',
  })
}

import { apiRequest } from './http'

/** Publisher directory (V2.2): profiles combined with signing keys and package counts. */
export interface PublisherEntry {
  publisherId: string
  displayName: string
  description: string
  homepage: string
  contactEmail: string
  keyRegistered: boolean
  providerPackages: number
  templatePackages: number
  updatedAt?: string | null
  updatedBy?: string | null
}

export interface PublisherProfileDefinition {
  displayName: string
  description: string
  homepage: string
  contactEmail: string
}

export function listPublishers(): Promise<PublisherEntry[]> {
  return apiRequest<PublisherEntry[]>('/api/v1/publishers')
}

export function savePublisher(
  publisherId: string,
  definition: PublisherProfileDefinition,
): Promise<PublisherEntry> {
  return apiRequest<PublisherEntry>(`/api/v1/publishers/${encodeURIComponent(publisherId)}`, {
    method: 'PUT',
    body: JSON.stringify(definition),
  })
}

export function deletePublisher(publisherId: string): Promise<void> {
  return apiRequest<void>(`/api/v1/publishers/${encodeURIComponent(publisherId)}`, {
    method: 'DELETE',
  })
}

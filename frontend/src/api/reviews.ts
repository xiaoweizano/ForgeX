import { apiRequest } from './http'
import type { PackageType } from './packages'

/** One community package review (V2.2, ADR-042). */
export interface CommunityReview {
  id: string
  packageType: PackageType
  packageId: string
  author: string
  /** 1–5. */
  rating: number
  comment: string
  createdAt: string
  updatedAt: string
}

export interface ReviewSummary {
  count: number
  averageRating?: number | null
}

export interface ReviewPage {
  items: CommunityReview[]
  summary: ReviewSummary
}

function reviewsPath(type: PackageType, packageId: string): string {
  const kind = type === 'provider' ? 'providers' : 'templates'
  return `/api/v1/${kind}/${encodeURIComponent(packageId)}/reviews`
}

export function listReviews(type: PackageType, packageId: string): Promise<ReviewPage> {
  return apiRequest<ReviewPage>(reviewsPath(type, packageId))
}

export function saveReview(
  type: PackageType,
  packageId: string,
  rating: number,
  comment?: string,
): Promise<CommunityReview> {
  return apiRequest<CommunityReview>(reviewsPath(type, packageId), {
    method: 'PUT',
    body: JSON.stringify({ rating, comment: comment ?? '' }),
  })
}

export function deleteOwnReview(type: PackageType, packageId: string): Promise<void> {
  return apiRequest<void>(reviewsPath(type, packageId), { method: 'DELETE' })
}

/** Administrator moderation: removes any review (audited as package.review.moderate). */
export function moderateReview(reviewId: string): Promise<void> {
  return apiRequest<void>(`/api/v1/packages/reviews/${encodeURIComponent(reviewId)}`, {
    method: 'DELETE',
  })
}

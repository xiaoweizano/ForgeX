import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import * as usersApi from '@/api/users'
import UsersView from '@/features/users/UsersView.vue'

const mockAuth = { isAdmin: true }

vi.mock('@/api/users', () => ({
  listUsers: vi.fn(),
  createUser: vi.fn(),
  updateUser: vi.fn(),
  resetUserPassword: vi.fn(),
}))

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => mockAuth,
}))

const api = vi.mocked(usersApi)

const accounts: usersApi.UserAccount[] = [
  {
    id: 'U1',
    username: 'bootstrap-admin',
    displayName: 'Bootstrap Admin',
    role: 'ADMIN',
    status: 'ACTIVE',
    createdAt: '2026-12-19T00:00:00Z',
    updatedAt: '2026-12-19T00:00:00Z',
  },
  {
    id: 'U2',
    username: 'member-two',
    displayName: null,
    role: 'MEMBER',
    status: 'ACTIVE',
    createdAt: '2026-12-19T00:00:00Z',
    updatedAt: '2026-12-19T00:00:00Z',
  },
]

function mountView() {
  return mount(UsersView, { global: { plugins: [ElementPlus] } })
}

describe('UsersView', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    mockAuth.isAdmin = true
  })

  it('lists accounts with roles and statuses', async () => {
    api.listUsers.mockResolvedValue(accounts)
    const wrapper = mountView()
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('bootstrap-admin')
    expect(text).toContain('member-two')
    expect(text).toContain('ADMIN')
    expect(text).toContain('MEMBER')
    expect(text).toContain('ACTIVE')
  })

  it('creates an account and refreshes the list', async () => {
    api.listUsers.mockResolvedValue(accounts)
    api.createUser.mockResolvedValue({
      ...accounts[1],
      id: 'U3',
      username: 'new-member',
      role: 'MEMBER',
    })
    const wrapper = mountView()
    await flushPromises()

    await wrapper.find('input[aria-label="New username"]').setValue('new-member')
    await wrapper.find('input[aria-label="New password"]').setValue('long-enough-pw')
    await wrapper.findAll('button').find((button) => button.text() === 'Create')!.trigger('click')
    await flushPromises()

    expect(api.createUser).toHaveBeenCalledWith({
      username: 'new-member',
      password: 'long-enough-pw',
      displayName: undefined,
      role: 'MEMBER',
    })
    expect(wrapper.text()).toContain('Account "new-member" created.')
    expect(api.listUsers).toHaveBeenCalledTimes(2)
  })

  it('toggles a role and a status with the matching update request', async () => {
    api.listUsers.mockResolvedValue(accounts)
    api.updateUser.mockResolvedValue({ ...accounts[1], role: 'ADMIN' })
    const wrapper = mountView()
    await flushPromises()

    await wrapper.findAll('button').find((button) => button.text() === 'Make admin')!.trigger('click')
    await flushPromises()
    expect(api.updateUser).toHaveBeenCalledWith('U2', { role: 'ADMIN' })

    await wrapper.findAll('button').find((button) => button.text() === 'Disable')!.trigger('click')
    await flushPromises()
    expect(api.updateUser).toHaveBeenCalledWith('U1', { status: 'DISABLED' })
  })

  it('surfaces update failures such as the last-administrator guard', async () => {
    api.listUsers.mockResolvedValue(accounts)
    api.updateUser.mockRejectedValue({
      code: 'CONFLICT',
      message: 'At least one active administrator must remain; promote another user first.',
    })
    const wrapper = mountView()
    await flushPromises()

    await wrapper.findAll('button').find((button) => button.text() === 'Make member')!.trigger('click')
    await flushPromises()
    expect(wrapper.find('[role="alert"]').text()).toContain('At least one active administrator')
  })

  it('hides the management surface from non-administrators', async () => {
    mockAuth.isAdmin = false
    const wrapper = mountView()
    await flushPromises()

    expect(wrapper.text()).toContain('administrators only')
    expect(api.listUsers).not.toHaveBeenCalled()
  })
})

import {
  addPhoneNumber,
  adminDeleteUser,
  adminReactivateUser,
  adminResetPassword,
  adminSuspendUser,
  adminUpdateUser,
  getCurrentUserProfile,
  getUserById,
  listAllUsers,
  registerCustomer,
  registerHost,
  searchUsersPaged,
  selfDisableAccount,
  updateCurrentUserProfile
} from './user.service.js';

export async function registerCustomerHandler(req, res, next) {
  try {
    const created = await registerCustomer(req.body);
    return res.status(201).json(created);
  } catch (err) {
    return next(err);
  }
}

export async function registerHostHandler(req, res, next) {
  try {
    const created = await registerHost(req.body);
    return res.status(201).json(created);
  } catch (err) {
    return next(err);
  }
}

export async function getCurrentUserHandler(req, res, next) {
  try {
    const profile = await getCurrentUserProfile(req.user.userId);
    return res.status(200).json(profile);
  } catch (err) {
    return next(err);
  }
}

export async function updateCurrentUserHandler(req, res, next) {
  try {
    const updated = await updateCurrentUserProfile(req.user.userId, req.body);
    return res.status(200).json(updated);
  } catch (err) {
    return next(err);
  }
}

export async function addPhoneNumberHandler(req, res, next) {
  try {
    const updated = await addPhoneNumber(req.user.userId, req.body);
    return res.status(200).json(updated);
  } catch (err) {
    return next(err);
  }
}

export async function selfDisableAccountHandler(req, res, next) {
  try {
    const disabled = await selfDisableAccount(req.user.userId);
    return res.status(200).json(disabled);
  } catch (err) {
    return next(err);
  }
}

export async function listUsersHandler(req, res, next) {
  try {
    const { page, size, search, role, status, sortBy, sortDir } = req.query;
    const hasFilterOrPaging =
      page !== undefined ||
      size !== undefined ||
      search !== undefined ||
      role !== undefined ||
      status !== undefined;

    if (hasFilterOrPaging) {
      const result = await searchUsersPaged({
        search,
        role,
        status,
        page: page ?? 0,
        size: size ?? 20,
        sortBy,
        sortDir
      });
      return res.status(200).json(result);
    }

    const users = await listAllUsers();
    return res.status(200).json(users);
  } catch (err) {
    return next(err);
  }
}

export async function getUserByIdHandler(req, res, next) {
  try {
    const user = await getUserById(req.params.userId);
    return res.status(200).json(user);
  } catch (err) {
    return next(err);
  }
}

export async function adminSuspendUserHandler(req, res, next) {
  try {
    const user = await adminSuspendUser(req.params.userId, req.user.userId);
    return res.status(200).json(user);
  } catch (err) {
    return next(err);
  }
}

export async function adminReactivateUserHandler(req, res, next) {
  try {
    const user = await adminReactivateUser(req.params.userId, req.user.userId);
    return res.status(200).json(user);
  } catch (err) {
    return next(err);
  }
}

export async function adminResetPasswordHandler(req, res, next) {
  try {
    const user = await adminResetPassword(req.params.userId, req.body, req.user.userId);
    return res.status(200).json(user);
  } catch (err) {
    return next(err);
  }
}

export async function adminUpdateUserHandler(req, res, next) {
  try {
    const user = await adminUpdateUser(req.params.userId, req.body);
    return res.status(200).json(user);
  } catch (err) {
    return next(err);
  }
}

export async function adminDeleteUserHandler(req, res, next) {
  try {
    const user = await adminDeleteUser(req.params.userId);
    return res.status(200).json(user);
  } catch (err) {
    return next(err);
  }
}

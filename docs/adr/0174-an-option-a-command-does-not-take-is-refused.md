# 0174 — An option a command does not take is refused

- Status: Accepted
- Date: 2026-12-31

## Context

The CLI ignored what it did not know. `convert … --gaurd` wrote an unguarded
output and exited 0: the user believed in a check that never ran. An option
with no value, and a second input file, were ignored as well.

## Decision

Each command declares the options and the number of files it takes. An
unknown option, one of another command, an option without its value and an
argument too many are refused before any file is read, exit 2, with the
options the command takes.

## Consequences

A script that passes an option its command ignored now fails, and says why.
A test compares the declared options with the ones the help names.

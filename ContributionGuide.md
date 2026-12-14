
# Contribution Guide

This document is to document how contribution to CaDoodle works. 

## 1) Build the software from source

Go to the main readme and checkout the main branch. Build the code from source using the instructions. 

## 2) Understand the Repository structure

CaDoodle is an application made up of the UI application CaDoodle-Application with some submodules added to it for the model. 

BowlerStudio robotics engine which provides the 3d engine and the splash screen system

bowler-script-kernel which provides the git file system, the download manager of plugins and all of the language supports. 

java-bowler which provides core math features and kinematics

JCSG which provides the CAD kernel

These modules are connected to CaDoodle-Application as git submodules

```

CaDoodle-Application
  |
  ---BowlerStudio
  		|
  		---bowler-scripting-kernel
  			|
  			---java-bowler
  			|
  			---JCSG
```

## 3) Make a Bug Report or Feature Request

Make a feature request or bug report

https://github.com/CommonWealthRobotics/CaDoodle-Application/issues/new/choose 
 
The Repo has a template for the information to document what you would like to see done. I like to start there to keep a running history of a feature. The URL of this issue will be used in all the following steps. 

Keep any relevant conversation about the feature or issue in this thread to keep it together. 

## 4) (Outside contributors only) Make forks/branches of the repositories you wish to change

If you only make changes to the top level project CaDoodle-Application, just make a fork of that. If you need to make a contribution across many repositories, fork each layer up to CaDoodle-Application. 

## 5) Implement the feature in a branch

Make a branch name with your initials and the title of the issue from step 3. 

Make sure each commit contains the URL of the issue from step 3. 

Once you have at least one commit, make a draft PR of the feature on the main line repository it will eventually be merged into. If I can see work in progress, it is easier for me to help. 

If you are modifying multiple repositories, then you will need one PR for each. 

Commit often with small changes and a message that describes reason for the specific change. Or at the very least do your best to do that :)

Use Java 8-compatible syntax and standard-library APIs in all new or modified Java code, including tests, even when building with a newer JDK.

From the repository root, format the code before running the full unit-test suite:

```sh
./format.sh && ./gradlew test
```

For a Linux environment without a display, use Xvfb for the JavaFX tests:

```sh
./format.sh && xvfb-run -a -s '-screen 0 1024x768x24' ./gradlew test
```

CI checks formatting instead of fixing it. CI uses `spotlessCheck` and excludes
`spotlessApply` from builds and tests with `-x spotlessApply`.

## 6) Finalizing the feature and merging

All unit tests must pass before the task is complete. Repeat formatting and the full test run after further code changes; filtered tests do not replace the full suite. If validation is blocked, report the blocker and state that validation is incomplete.

Mark the PR(s) as ready for review and request a review from a maintainer. 

Once the review is in, the mainteiners will merge the PR's in order. 







